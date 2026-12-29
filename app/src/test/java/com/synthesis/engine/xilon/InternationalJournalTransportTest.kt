package com.synthesis.engine.xilon

import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

class InternationalJournalTransportTest {
    @Test fun simbadHasBoundedTapExecutionTimeWithoutExtendingOtherMirrors() {
        val source = InternationalCatalogAudit.sources(97.0967865903209,-65.5793115481931).first()
        assertTrue(source.urls.first().startsWith("https://simbad.idia.ac.za/"))
        assertEquals(3, source.urls.size)
        val audit = InternationalCatalogAudit
        source.urls.forEach { url ->
            val call = audit.newCatalogCall(source,url)
            assertEquals(TimeUnit.SECONDS.toNanos(60),call.timeout().timeoutNanos())
            assertEquals("https", call.request().url.scheme)
            assertEquals(50_000, audit.catalogClient(source).readTimeoutMillis)
        }
        val viz = InternationalCatalogAudit.sources(97.0,-65.0).single { it.name == "VizieR Gaia DR3" }
        assertEquals(TimeUnit.SECONDS.toNanos(18), audit.newCatalogCall(viz,viz.urls.first()).timeout().timeoutNanos())
        assertEquals(25_000, audit.catalogClient(viz).readTimeoutMillis)
        assertEquals("TRANSPORT_TIMEOUT",audit.failureCode(java.io.InterruptedIOException("timeout")))
        assertEquals("IO_InterruptedIOException",audit.failureCode(java.io.InterruptedIOException("interrupted")))
    }

    private val request = Request.Builder().url("https://archive.eso.org/example").build()

    @Test fun fullRecordWithLongModifiedUtfStringsRoundTripsWithoutDroppingPage() {
        val root = Files.createTempDirectory("catalog-size").toFile()
        try {
            val receipt = InternationalPageJournal.Page(
                "é".repeat(30_000), "b".repeat(60_000),
                "A".repeat(InternationalPageJournal.MAX_BODY_BYTES - 2) + "é", 1,
            )
            InternationalPageJournal(root, "scope").append(receipt)
            val pages = ArrayList<InternationalPageJournal.Page>()
            InternationalPageJournal(root, "scope").replay { pages += it; true }
            assertEquals(listOf(receipt), pages)
            assertFalse(root.listFiles().orEmpty().any { ".retained-" in it.name })
        } finally { root.deleteRecursively() }
    }

    @Test fun invalidSuffixAndOrphanStagingAreRetainedButNeverReplayed() {
        val root = Files.createTempDirectory("catalog-custody").toFile()
        try {
            val receipt = InternationalPageJournal.Page("request", "endpoint", "A", 1)
            val active = InternationalPageJournal(root, "scope")
            active.append(receipt)
            active.append(receipt.copy(body = "B"))
            active.append(receipt.copy(body = "C"))
            val folder = root.listFiles()!!.single()
            val bad = folder.resolve("1.page")
            val damaged = bad.readBytes().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
            bad.writeBytes(damaged)
            val suffix = folder.resolve("2.page").readBytes()
            folder.resolve("leftover.tmp").writeText("uncommitted")
            val restored = ArrayList<InternationalPageJournal.Page>()
            val reopened = InternationalPageJournal(root, "scope")
            reopened.replay { restored += it; true }
            assertEquals(listOf(receipt), restored)
            val retained = root.listFiles()!!.single { ".retained-" in it.name }
            assertArrayEquals(damaged, retained.resolve("1.page").readBytes())
            assertArrayEquals(suffix, retained.resolve("2.page").readBytes())
            assertEquals("uncommitted", retained.resolve("leftover.tmp").readText())
            reopened.append(receipt.copy(body = "fresh"))
            val replay = ArrayList<String>()
            reopened.replay { replay += it.body; true }
            assertEquals(listOf("A", "fresh"), replay)
        } finally { root.deleteRecursively() }
    }

    @Test fun appendRejectsInvalidTimeUnpairedUtfAndOverwritingAcknowledgedIndex() {
        val root = Files.createTempDirectory("catalog-no-replace").toFile()
        try {
            val journal = InternationalPageJournal(root, "scope")
            val receipt = InternationalPageJournal.Page("request", "endpoint", "saved", 1)
            assertThrows(IllegalArgumentException::class.java) { journal.append(receipt.copy(checkedAt = 0)) }
            assertThrows(IOException::class.java) { journal.append(receipt.copy(body = "\uD800")) }
            journal.append(receipt)
            val stale = InternationalPageJournal(root, "scope")
            assertThrows(IOException::class.java) { stale.append(receipt.copy(body = "replace")) }
            val replay = ArrayList<String>()
            stale.replay { replay += it.body; true }
            assertEquals(listOf("saved"), replay)
        } finally { root.deleteRecursively() }
    }

    private fun response(bytes: ByteArray, declared: Long = bytes.size.toLong()): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("transport control").code(200)
            .body(object : ResponseBody() {
                private val buffer = Buffer().write(bytes)
                override fun contentType(): MediaType? = null
                override fun contentLength(): Long = declared
                override fun source(): BufferedSource = buffer
            }).build()

    @Test fun rejectsLengthMismatchOversizedBodyAndMalformedUtf8() {
        val audit = InternationalCatalogAudit
        response("é".toByteArray()).use { assertEquals("é", audit.readCompleteUtf8(it, 2)) }
        response(byteArrayOf(65), 2).use {
            assertThrows(IllegalArgumentException::class.java) { audit.readCompleteUtf8(it, 10) }
        }
        response(byteArrayOf(65, 66), -1).use {
            assertThrows(IllegalArgumentException::class.java) { audit.readCompleteUtf8(it, 1) }
        }
        response(byteArrayOf(0xC3.toByte(), 0x28)).use {
            assertThrows(IOException::class.java) { audit.readCompleteUtf8(it, 10) }
        }
    }

    @Test fun cancellationReachesCallWhileBodyIsBeingReadAndClosesResource() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val streaming = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    entered.complete(Unit)
                    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
                    while (!chain.call().isCanceled() && System.nanoTime() < until) Thread.sleep(5)
                    if (!chain.call().isCanceled()) throw AssertionError("Cancellation did not reach the running call")
                    throw IOException("cancelled transport control")
                }
                override fun timeout(): Timeout = Timeout.NONE
                override fun close() { closed.complete(Unit) }
            }.buffer()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("control").code(200)
                .body(object : ResponseBody() {
                    override fun contentType(): MediaType? = null
                    override fun contentLength() = -1L
                    override fun source() = streaming
                }).build()
        }.build()
        val call = client.newCall(request)
        val job = launch { InternationalCatalogAudit.readCall(call) { InternationalCatalogAudit.readCompleteUtf8(it, 10) } }
        withTimeout(3_000) { entered.await() }
        job.cancelAndJoin()
        withTimeout(3_000) { closed.await() }
        assertTrue(call.isCanceled())
        Unit
    }

    @Test fun sameHostRedirectCannotStandInForAnExactPage() = runBlocking {
        val source = InternationalCatalogAudit.sources(0.0, 0.0).first()
        val result = runCatching {
            InternationalCatalogAudit.paged(source, source.urls.first(), 0.0, 0.0) {
                "oid,main_id,otype,ra,dec\n1,A,Star,0,0" to source.urls.first().substringBefore("/simbad/") + "/different"
            }
        }
        assertTrue(result.isFailure)
    }
}

