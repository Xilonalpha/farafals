package com.synthesis

import com.synthesis.service.worker.HunterMastIndexCache
import com.synthesis.service.worker.HunterResumableTransport
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HunterResumableTransportTest {
    @get:Rule val folder = TemporaryFolder()

    // Arbitrary bytes for HTTP protocol tests, not photometry or simulated observations.
    private val payload = ByteArray(150_000) { (it % 251).toByte() }
    private val split = 33_019
    private val etag = "\"index-v1\""

    private fun Socket.headers(): Map<String, String> =
        getInputStream().bufferedReader(Charsets.US_ASCII).let { reader ->
            check(reader.readLine().startsWith("GET "))
            generateSequence { reader.readLine()?.takeUnless(String::isEmpty) }.associate {
                it.substringBefore(':').lowercase(java.util.Locale.US) to it.substringAfter(':').trim()
            }
        }

    private fun Socket.send(status: String, length: Int, bytes: ByteArray, extras: String = "") {
        getOutputStream().apply {
            write(("HTTP/1.1 $status\r\nContent-Length: $length\r\nConnection: close\r\n$extras\r\n").toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }

    private fun server(handler: (ServerSocket, String) -> Unit, test: (String) -> Unit) {
        ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1")).use { socket ->
            socket.soTimeout = 12_000
            val url = "http://127.0.0.1:${socket.localPort}/index"
            var backgroundError: Throwable? = null
            val job = thread(isDaemon = true) { try { handler(socket, url) } catch (e: Throwable) { backgroundError = e } }
            try { test(url) } finally { job.join(13_000) }
            assertFalse("test server did not finish", job.isAlive)
            backgroundError?.let { throw AssertionError("scripted HTTP peer failed", it) }
        }
    }

    private fun transport(dir: File = folder.newFolder()) = HunterResumableTransport(
        OkHttpClient.Builder().retryOnConnectionFailure(false).followRedirects(false)
            .connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS).build(), dir,
    )

    @Test fun diskReservationRejectsAdvertisedTransferBeforeStaging() {
        val dir = folder.newFolder()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val body = object : okhttp3.ResponseBody() {
                override fun contentType(): okhttp3.MediaType? = null
                override fun contentLength(): Long = 64_000
                override fun source(): okio.BufferedSource = okio.Buffer()
            }
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("fixture").body(body).build()
        }.build()
        val failure = runCatching {
            runBlocking {
                HunterResumableTransport(client, dir).download(
                    "https://example.invalid/mock", Int.MAX_VALUE, { _, _ -> },
                    asFile = true, minFreeBytes = Long.MAX_VALUE,
                )
            }
        }.exceptionOrNull()
        assertTrue(failure is HunterResumableTransport.LocalStorage)
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test fun simultaneousAtomicWritersNeverShareTempOrMixPublishedBytes() {
        val dir = java.nio.file.Files.createTempDirectory("hunter-atomic").toFile()
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val file = java.io.File(dir, "snapshot")
            val candidates = (1..16).map { id -> ByteArray(65_536) { id.toByte() } }
            val failures = pool.invokeAll(candidates.map { b ->
                java.util.concurrent.Callable { HunterResumableTransport.atomicWrite(file, b) }
            })
            failures.forEach { it.get() }
            val published = file.readBytes()
            assertTrue(candidates.any { it.contentEquals(published) })
            assertEquals(listOf(file.name), dir.listFiles()?.map { it.name })
        } finally {
            pool.shutdownNow()
            dir.deleteRecursively()
        }
    }

    @Test fun sameLengthDamagedPrefixRequiresFullFreshTransfer() {
        val dir = folder.newFolder()
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n") }
            peer.accept().use { c ->
                assertNull(c.headers()["range"])
                c.send("200 OK", payload.size, payload)
            }
        }) { url ->
            val t = transport(dir)
            val result = runBlocking {
                t.download(url, payload.size, { _, _ -> }, failure = {
                    val part = dir.listFiles()!!.single { it.name.startsWith("part-") }
                    java.io.RandomAccessFile(part, "rw").use { it.writeByte(99) }
                }, asFile = true)
            } as HunterResumableTransport.Result.FileData
            result.use {
                assertEquals(payload.size.toLong(), it.length)
                assertEquals(HunterResumableTransport.sha(payload), it.sha256)
                assertArrayEquals(payload, it.file.readBytes())
                assertFalse(dir.listFiles()!!.any { staged -> staged.name.startsWith("part-") || staged.name.startsWith("meta-") })
            }
            result.close()
            assertFalse(result.file.exists())
        }
    }

    @Test fun retryAfterLargerThanMinuteIsNotClampedAndFutureHttpDateIsNotFloored() {
        val ref = java.time.Instant.parse("2026-01-01T00:00:00.600Z").toEpochMilli()
        assertEquals(120_000L, HunterResumableTransport.retryDelayMs("120", ref))
        assertEquals(400L, HunterResumableTransport.retryDelayMs("Thu, 01 Jan 2026 00:00:01 GMT", ref))
        assertEquals(0L, HunterResumableTransport.retryDelayMs("-2", ref))
    }

    @Test fun originRetrySurvivesFreshTransportAndAbandonedFilesAreReclaimed() {
        val dir = folder.newFolder()
        val orphan = File(dir, "ready-hunter-abandoned.fits").apply { writeBytes(payload.copyOf(20)) }
        var sentAt = 0L
        server({ peer, _ ->
            peer.accept().use { c ->
                c.headers()
                sentAt = System.nanoTime()
                c.send("503 Service Unavailable", 0, byteArrayOf(), "Retry-After: 2\r\n")
            }
            peer.accept().use { c ->
                c.headers()
                assertTrue(System.nanoTime() - sentAt >= 1_800_000_000L)
                c.send("200 OK", payload.size, payload)
            }
        }) { url ->
            assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                runBlocking {
                    transport(dir).download(url, payload.size, { _, _ -> },
                        failure = { throw kotlinx.coroutines.CancellationException() })
                }
            }
            val result = runBlocking { transport(dir).download(url, payload.size, { _, _ -> }) }
                as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, result.body)
            assertFalse(orphan.exists())
            assertFalse(dir.listFiles()!!.any { it.name.startsWith("retry-") })
        }
    }

    @Test fun corruptOriginRetryDoesNotBlockRequestsOrDiscardVerifiedPartial() {
        for (invalidRetry in listOf("", "not-a-deadline", "9".repeat(21))) {
            val dir = folder.newFolder()
            server({ peer, _ ->
                peer.accept().use { c ->
                    val headers = c.headers()
                    assertEquals("bytes=$split-", headers["range"])
                    assertEquals(etag, headers["if-range"])
                    val suffix = payload.copyOfRange(split, payload.size)
                    c.send("206 Partial Content", suffix.size, suffix,
                        "ETag: $etag\r\nContent-Range: bytes $split-${payload.lastIndex}/${payload.size}\r\n")
                }
            }) { url ->
                val key = HunterResumableTransport.sha(url.toByteArray())
                val prefix = payload.copyOf(split)
                File(dir, "part-$key").writeBytes(prefix)
                File(dir, "meta-$key").writeText(
                    "${payload.size}\n$etag\n$split\n${HunterResumableTransport.sha(prefix)}")
                val origin = url.substringBeforeLast('/')
                val retry = File(dir, "retry-${HunterResumableTransport.sha(origin.toByteArray())}")
                retry.writeText(invalidRetry)
                val result = runBlocking { transport(dir).download(url, payload.size, { _, _ -> }) }
                    as HunterResumableTransport.Result.Data
                assertArrayEquals(payload, result.body)
                assertFalse(retry.exists())
            }
        }
    }

    @Test fun brokenSocketResumesOnlyMissingBytes() {
        server({ peer, _ ->
            peer.accept().use { connection ->
                assertNull(connection.headers()["range"])
                // Deliberately close the actual TCP connection before the advertised body ends.
                connection.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n")
            }
            peer.accept().use { connection ->
                val headers = connection.headers()
                assertEquals("bytes=$split-", headers["range"])
                assertEquals(etag, headers["if-range"])
                assertEquals("identity", headers["accept-encoding"])
                connection.send("206 Partial Content", payload.size - split, payload.copyOfRange(split, payload.size),
                    "ETag: $etag\r\nContent-Range: bytes $split-${payload.lastIndex}/${payload.size}\r\n")
            }
        }) { url ->
            val t = transport()
            val progress = mutableListOf<Long>()
            val errors = mutableListOf<IOException>()
            val start = System.nanoTime()
            val data = runBlocking {
                t.download(url, payload.size, { got, _ -> progress.add(got) }, { errors.add(it) })
            } as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
            assertEquals(1, errors.size)
            assertTrue(errors.single() is java.net.ProtocolException || errors.single() is java.io.EOFException)
            assertTrue(progress.count { it == split.toLong() } >= 2)
            assertTrue("backoff was skipped", System.nanoTime() - start >= 900_000_000L)
        }
    }

    @Test fun changedRepresentationRestartsInsteadOfAppending() {
        val replacement = payload.reversedArray()
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n") }
            peer.accept().use { c ->
                assertEquals("bytes=$split-", c.headers()["range"])
                c.send("200 OK", replacement.size, replacement, "ETag: \"index-v2\"\r\n")
            }
        }) { url ->
            val data = runBlocking { transport().download(url, payload.size, { _, _ -> }) } as HunterResumableTransport.Result.Data
            assertArrayEquals(replacement, data.body)
        }
    }

    @Test fun inconsistentRangeIsNeverUsedAndRetriesFromZero() {
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n") }
            peer.accept().use { c ->
                assertEquals("bytes=$split-", c.headers()["range"])
                c.send("206 Partial Content", 1, byteArrayOf(42),
                    "ETag: \"different\"\r\nContent-Range: bytes ${split+1}-${split+1}/${payload.size}\r\n")
            }
            peer.accept().use { c ->
                assertNull(c.headers()["range"])
                c.send("200 OK", payload.size, payload, "ETag: $etag\r\n")
            }
        }) { url ->
            val issues = mutableListOf<IOException>()
            val data = runBlocking { transport().download(url, payload.size, { _, _ -> }, { issues.add(it) }) }
                as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
            assertTrue(issues.any { it is HunterResumableTransport.RangeMismatch })
        }
    }

    @Test fun interruptedResponseWithoutStrongValidatorRestartsFromZero() {
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: W/$etag\r\n") }
            peer.accept().use { c ->
                assertNull(c.headers()["range"])
                c.send("200 OK", payload.size, payload)
            }
        }) { url ->
            val data = runBlocking { transport().download(url, payload.size, { _, _ -> }) } as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
        }
    }

    @Test fun interruptedProcessCanResumeFromOnDiskValidator() {
        val dir = folder.newFolder()
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n") }
            peer.accept().use { c ->
                val h = c.headers()
                assertEquals("bytes=$split-", h["range"])
                assertEquals(etag, h["if-range"])
                c.send("206 Partial Content", payload.size - split, payload.copyOfRange(split, payload.size),
                    "ETag: $etag\r\nContent-Range: bytes $split-${payload.lastIndex}/${payload.size}\r\n")
            }
        }) { url ->
            assertThrows(kotlinx.coroutines.CancellationException::class.java) {
                runBlocking {
                    transport(dir).download(url, payload.size, { _, _ -> },
                        failure = { throw kotlinx.coroutines.CancellationException("End first execution") })
                }
            }
            val data = runBlocking { transport(dir).download(url, payload.size, { _, _ -> }) } as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
        }
    }

    @Test fun rejectedRangeCannotProduceAFalseSuccess() {
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload.copyOf(split), "ETag: $etag\r\n") }
            peer.accept().use { c ->
                assertEquals("bytes=$split-", c.headers()["range"])
                c.send("416 Range Not Satisfiable", 0, byteArrayOf(), "Content-Range: bytes */${payload.size}\r\n")
            }
            peer.accept().use { c ->
                assertNull(c.headers()["range"])
                c.send("200 OK", payload.size, payload, "ETag: $etag\r\n")
            }
        }) { url ->
            val failures = mutableListOf<IOException>()
            val data = runBlocking { transport().download(url, payload.size, { _, _ -> }, { failures.add(it) }) }
                as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
            assertTrue(failures.any { (it as? HunterResumableTransport.Http)?.status == 416 })
        }
    }

    @Test fun serverAvailabilityReturnsWithoutAnotherStart() {
        server({ peer, _ ->
            peer.accept().use { c ->
                c.headers()
                c.send("503 Service Unavailable", 0, byteArrayOf(), "Retry-After: 1\r\n")
            }
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size, payload) }
        }) { url ->
            val calls = mutableListOf<IOException>()
            val data = runBlocking { transport().download(url, payload.size, { _, _ -> }, { calls.add(it) }) }
                as HunterResumableTransport.Result.Data
            assertArrayEquals(payload, data.body)
            assertEquals(503, (calls.single() as HunterResumableTransport.Http).status)
        }
    }

    @Test fun excessDeclaredBytesAreRefused() {
        server({ peer, _ ->
            peer.accept().use { c -> c.headers(); c.send("200 OK", payload.size + 1, byteArrayOf(), "ETag: $etag\r\n") }
        }) { url ->
            assertThrows(HunterResumableTransport.TooLarge::class.java) {
                runBlocking { transport().download(url, payload.size, { _, _ -> }) }
            }
        }
    }

    @Test fun validatedCacheSurvivesReopeningRejectsCorruptionAndExpires() {
        val dir = folder.newFolder()
        val firstStore = HunterMastIndexCache(dir)
        firstStore.writeValidated(97, payload, HunterResumableTransport.sha(payload))
        val nextStore = HunterMastIndexCache(dir)
        assertArrayEquals(payload, nextStore.read(97, payload.size))
        assertNull(nextStore.read(98, payload.size))
        val entry = dir.listFiles()!!.single()
        assertNull(HunterMastIndexCache(dir) { entry.lastModified() + 86_400_001 }.read(97, payload.size))
        java.io.RandomAccessFile(entry, "rw").use { it.seek(entry.length() - 1); it.write(255) }
        assertNull(nextStore.read(97, payload.size))
    }

    @Test fun streamedIndexBeyondOldByteLimitChecksIntegrityAndPreservesPreviousCache() {
        val store = HunterMastIndexCache(folder.newFolder())
        val source = folder.newFile()
        source.bufferedWriter().use { out ->
            repeat(180) { out.write(" ".repeat(65536)) }
            for (id in 1..1000) out.write("tess2018206045859-s0097-" + id.toString().padStart(16,'0') + "-0100-s_lc.fits")
        }
        val hash = HunterResumableTransport.sha(source.readBytes())
        val parsed = store.downloaded(97,source,hash) {}
        assertEquals(1000,parsed.products.size)
        store.store(97,source,parsed) {}
        assertEquals(parsed,store.cached(97) {})
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            store.store(97,source,parsed) { throw java.util.concurrent.CancellationException() }
        }
        source.appendText(" ")
        assertThrows(IOException::class.java) { store.store(97,source,parsed) {} }
        assertEquals(parsed,store.cached(97) {})
        assertThrows(IllegalArgumentException::class.java) { store.downloaded(97,source,hash) {} }
        store.writeValidated(97,source.readBytes(),hash)
        assertNull(store.cached(97) {})
    }
}
