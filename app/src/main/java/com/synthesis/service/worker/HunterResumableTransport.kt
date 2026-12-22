package com.synthesis.service.worker

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.ProtocolException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response

/** One transfer at a time (the survey runner holds its mutex). No redirects are followed here. */
internal class HunterResumableTransport(private val client: OkHttpClient, private val dir: File) {
    class Http(val status: Int, val retryAfter: String?) : IOException("HTTP $status")
    class TooLarge : IOException()
    class LocalStorage(cause: IOException) : IOException(cause)
    class RangeMismatch : ProtocolException("Inconsistent Content-Range")
    sealed interface Result {
        data class Data(val body: ByteArray) : Result
        class FileData(val file: File, val length: Long, val sha256: String) : Result, AutoCloseable {
            override fun close() {
                synchronized(diskGate) {
                    Files.deleteIfExists(file.toPath())
                    ownedFiles.remove(file.absolutePath)
                }
            }
        }
        data class Redirect(val location: String?, val status: Int) : Result
    }

    private data class Partial(val offset: Long, val total: Long, val tag: String, val sha256: String)
    private val range = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)")

    suspend fun download(
        url: String, max: Int, progress: (Long, Long?) -> Unit,
        failure: (IOException) -> Unit = {},
        onAttempt: () -> Unit = {},
        afterChunk: (Call, Long, Long?) -> Unit = { _, _, _ -> },
        asFile: Boolean = false,
        minFreeBytes: Long = 0,
    ): Result {
        require(minFreeBytes >= 0)
        val key = sha(url.toByteArray())
        val part = File(dir, "part-$key")
        val meta = File(dir, "meta-$key")
        val origin = url.toHttpUrl().let { "${it.scheme}://${it.host}:${it.port}" }
        val retryFile = File(dir, "retry-" + sha(origin.toByteArray()))
        repeat(4) { attempt ->
            while (true) {
                val deadline = synchronized(diskGate) { storedRetryDeadline(retryFile) }
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                delay(minOf(remaining, 60_000L))
            }
            onAttempt()
            val old = synchronized(diskGate) {
                disk {
                    // Hunter worker and foreground service share one Android process.
                    // After process death these names have no live owner; in-process leases are kept.
                    dir.listFiles()?.filter { it.name.startsWith("ready-hunter-") &&
                        it.name.endsWith(".fits") && it.absolutePath !in ownedFiles }?.forEach {
                        Files.deleteIfExists(it.toPath())
                    }
                }
                previous(part, meta, max)
            }
            try {
                return transfer(url, max, part, meta, old, progress, afterChunk, asFile, minFreeBytes)
            } catch (e: IOException) {
                val transient = when (e) {
                    is TooLarge, is LocalStorage, is SSLPeerUnverifiedException -> false
                    is Http -> e.status == 408 || e.status == 429 || e.status in 500..599 ||
                        (e.status == 416 && old != null)
                    else -> true
                }
                if (!transient) throw e
                val now = System.currentTimeMillis()
                val advice = retryDelayMs((e as? Http)?.retryAfter, now)
                if (advice > 0) synchronized(diskGate) { disk {
                    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Transfer directory unavailable")
                    val deadline = now + minOf(advice, Long.MAX_VALUE - now)
                    atomicWrite(retryFile, maxOf(deadline, storedRetryDeadline(retryFile)).toString().toByteArray())
                } }
                failure(e)
                if (e is RangeMismatch || (e is Http && e.status == 416)) {
                    synchronized(diskGate) { discard(part, meta) }
                }
                if (attempt == 3) throw e
                delay((1L shl attempt) * 1000)

            }
        }
        error("Transfer loop exhausted")
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun transfer(
        url: String, max: Int, part: File, meta: File, old: Partial?,
        progress: (Long, Long?) -> Unit, afterChunk: (Call, Long, Long?) -> Unit, asFile: Boolean,
        minFreeBytes: Long,
    ): Result = suspendCancellableCoroutine { continuation ->
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        if (old != null) request.header("Range", "bytes=${old.offset}-").header("If-Range", old.tag)
        val call = client.newCall(request.build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWith(kotlin.Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    synchronized(diskGate) { response.use { r ->
                        if (!continuation.isActive) throw kotlinx.coroutines.CancellationException()
                        if (r.code == 302 || r.code == 307) {
                            discard(part, meta)
                            return@use Result.Redirect(r.header("Location"), r.code)
                        }
                        if (r.code !in listOf(200, 206)) throw Http(r.code, r.header("Retry-After"))
                        val body = r.body ?: throw EOFException("Missing response body")
                        val encoded = r.header("Content-Encoding")?.equals("identity", true) == false
                        if (encoded) {
                            if (r.code == 206) throw RangeMismatch()
                            throw ProtocolException("Unexpected response encoding")
                        }
                        val advertised = body.contentLength().takeIf { it >= 0 }
                        if (advertised == null && r.protocol in setOf(Protocol.HTTP_1_0, Protocol.HTTP_1_1) &&
                            !r.header("Transfer-Encoding").equals("chunked", ignoreCase = true)) {
                            throw ProtocolException("HTTP response has no verifiable body framing")
                        }
                        val tag = r.header("ETag")?.takeIf(::strongTag)
                        val offset: Long
                        val total: Long?
                        if (r.code == 206) {
                            val groups = r.header("Content-Range")?.let(range::matchEntire)
                            val start = groups?.groupValues?.get(1)?.toLongOrNull()
                            val end = groups?.groupValues?.get(2)?.toLongOrNull()
                            val whole = groups?.groupValues?.get(3)?.toLongOrNull()
                            if (old == null || start != old.offset || whole != old.total ||
                                end != old.total - 1 || tag != old.tag ||
                                (advertised != null && advertised != old.total - old.offset)) throw RangeMismatch()
                            offset = old.offset
                            total = old.total
                        } else {
                            offset = 0
                            total = advertised
                            if (total != null && total > max) throw TooLarge()
                            if (r.header("Content-Range") != null) throw RangeMismatch()
                            // A 200 response to Range is a full replacement, not an append.
                            discard(part, meta)
                        }
                        disk {
                            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Transfer directory unavailable")
                            // Bounded pool of six partials, even after long interruptions.
                            dir.listFiles()?.filter { it.name.startsWith("part-") && it != part }
                                ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach {
                                    discard(it, File(dir, "meta-" + it.name.removePrefix("part-")))
                                }
                        }
                        fun requireDiskRoom(additional: Long) {
                            if (minFreeBytes == 0L) return
                            val free = dir.usableSpace
                            if (free < minFreeBytes || additional > free - minFreeBytes)
                                throw LocalStorage(IOException("Transfer storage reserve reached"))
                        }
                        requireDiskRoom(total?.minus(offset) ?: 0L)
                        val digest = MessageDigest.getInstance("SHA-256")
                        if (offset > 0 && (part.length() != offset || disk { fileSha(part, digest) } != old?.sha256))
                            throw RangeMismatch()
                        val buffer = ByteArray(32 * 1024)
                        var count = offset
                        progress(count, total)
                        try {
                            disk { java.io.FileOutputStream(part, offset > 0) }.use { output ->
                                try {
                                    body.byteStream().use { input ->
                                        while (continuation.isActive) {
                                            val n = input.read(buffer)
                                            if (n < 0) break
                                            if (n > max - count) throw TooLarge()
                                            if (total != null && n > total - count) throw RangeMismatch()
                                            requireDiskRoom(n.toLong())
                                            disk { output.write(buffer, 0, n) }
                                            digest.update(buffer, 0, n)
                                            count += n
                                            progress(count, total)
                                            afterChunk(call, count, total)
                                        }
                                    }
                                } finally {
                                    if (total != null && count in 1 until total && tag != null) {
                                        disk {
                                            output.fd.sync()
                                            // Hash stream prefix independently of the staging file.
                                            val boundHash = digest.digest().hex()
                                            atomicWrite(meta, "$total\n$tag\n$count\n$boundHash".toByteArray())
                                        }
                                    } else if (asFile) {
                                        disk { output.fd.sync() }
                                    }
                                }
                            }
                        } catch (e: IOException) {
                            if (e !is TooLarge && e !is RangeMismatch && continuation.isActive) progress(count, total)
                            throw e
                        }
                        if (!continuation.isActive) throw kotlinx.coroutines.CancellationException()
                        if (total != null && count != total) throw EOFException("Incomplete MAST response")
                        if (count == 0L) throw EOFException("Empty MAST response")
                        val expected = digest.digest().hex()
                        if (asFile) {
                            if (part.length() != count || disk { fileSha(part) } != expected)
                                throw LocalStorage(EOFException("Staging file changed"))
                            progress(count, total ?: count)
                            return@use disk {
                                val complete = File.createTempFile("ready-hunter-", ".fits", dir)
                                try {
                                    Files.deleteIfExists(meta.toPath())
                                    Files.move(part.toPath(), complete.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                                    ownedFiles.add(complete.absolutePath)
                                    Result.FileData(complete, count, expected)
                                } catch (e: Throwable) {
                                    complete.delete()
                                    throw e
                                }
                            }
                        }
                        val bytes = disk { part.readBytes() }
                        if (bytes.size.toLong() != count || sha(bytes) != expected)
                            throw LocalStorage(EOFException("Staging file changed"))
                        discard(part, meta)
                        progress(count, total ?: count)
                        Result.Data(bytes)
                    } }
                }
                val owned = result.getOrNull() as? Result.FileData
                if (owned != null) {
                    continuation.resume(owned) { runCatching { owned.close() } }
                } else if (continuation.isActive) continuation.resumeWith(result)
            }
        })
    }

    private fun storedRetryDeadline(file: File): Long = disk {
        if (!file.exists()) return@disk 0L
        val deadline = if (file.length() in 1L..20L)
            file.readText(Charsets.US_ASCII).toLongOrNull()?.takeIf { it >= 0L } else null
        if (deadline == null) {
            // This advisory sidecar can be corrupted independently of the FITS prefix.
            // Retaining an invalid deadline would prevent all requests to this origin.
            Files.deleteIfExists(file.toPath())
            return@disk 0L
        }
        if (deadline <= System.currentTimeMillis()) Files.deleteIfExists(file.toPath())
        deadline
    }

    private fun previous(part: File, meta: File, max: Int): Partial? {
        val candidate = runCatching {
            if (meta.length() !in 4L..1024L) return@runCatching null
            val fields = meta.readLines()
            val length = fields.firstOrNull()?.toLongOrNull() ?: return@runCatching null
            val tag = fields.getOrNull(1)?.takeIf(::strongTag) ?: return@runCatching null
            if (fields.size != 4) return@runCatching null
            val offset = fields[2].toLongOrNull() ?: return@runCatching null
            val hash = fields[3].takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return@runCatching null
            val have = part.length()
            if (have != offset || have <= 0 || have >= length || length > max ||
                fileSha(part) != hash) null else Partial(have, length, tag, hash)
        }.getOrNull()
        if (candidate == null) discard(part, meta)
        return candidate
    }

    private fun discard(part: File, meta: File) = disk {
        Files.deleteIfExists(File(meta.parentFile, "${meta.name}.tmp").toPath())
        // Remove the binding first. A stale validator must never survive replacement.
        Files.deleteIfExists(meta.toPath())
        Files.deleteIfExists(part.toPath())
    }

    companion object {
        private val diskGate = Any()
        private val ownedFiles = mutableSetOf<String>()

        internal fun retryDelayMs(value: String?, now: Long): Long {
            val text = value?.trim().orEmpty()
            if (text.isEmpty()) return 0
            if (text.all { it in '0'..'9' })
                return (text.toLongOrNull() ?: Long.MAX_VALUE).coerceAtMost(Long.MAX_VALUE / 1000) * 1000
            return runCatching {
                val target = java.time.ZonedDateTime.parse(text, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                Math.subtractExact(target.toInstant().toEpochMilli(), now).coerceAtLeast(0)
            }.getOrDefault(0)
        }

        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

        // If a running digest is supplied, prime it independently with the verified bytes.
        private fun fileSha(file: File, running: MessageDigest? = null): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    running?.update(buffer, 0, n)
                }
            }
            return digest.digest().hex()
        }

        internal fun strongTag(tag: String) = tag.length in 2..512 && tag.first() == '"' &&
            tag.last() == '"' && tag.substring(1, tag.lastIndex).none { it <= ' ' || it == '"' || it == '\u007f' }

        internal fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

        internal fun atomicWrite(file: File, bytes: ByteArray, prefix: ByteArray? = null) {
            val tmp = Files.createTempFile(file.parentFile.toPath(), ".${file.name}-", ".tmp").toFile()
            try {
                tmp.outputStream().use { if (prefix != null) it.write(prefix); it.write(bytes); it.fd.sync() }
                Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                tmp.delete()
            }
        }

        private inline fun <T> disk(op: () -> T): T = try { op() } catch (e: IOException) { throw LocalStorage(e) }
    }
}
