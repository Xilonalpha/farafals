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
        data class Redirect(val location: String?, val status: Int) : Result
    }

    private data class Partial(val offset: Long, val total: Long, val tag: String)
    private val diskGate = Any()
    private val range = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)")

    suspend fun download(
        url: String, max: Int, progress: (Long, Long?) -> Unit,
        failure: (IOException) -> Unit = {},
        onAttempt: () -> Unit = {},
        afterChunk: (Call, Long, Long?) -> Unit = { _, _, _ -> },
    ): Result {
        val key = sha(url.toByteArray())
        val part = File(dir, "part-$key")
        val meta = File(dir, "meta-$key")
        repeat(4) { attempt ->
            onAttempt()
            val old = synchronized(diskGate) { previous(part, meta, max) }
            try {
                return transfer(url, max, part, meta, old, progress, afterChunk)
            } catch (e: IOException) {
                val transient = when (e) {
                    is TooLarge, is LocalStorage, is SSLPeerUnverifiedException -> false
                    is Http -> e.status == 408 || e.status == 429 || e.status in 500..599 ||
                        (e.status == 416 && old != null)
                    else -> true
                }
                if (!transient) throw e
                failure(e)
                if (e is RangeMismatch || (e is Http && e.status == 416)) {
                    synchronized(diskGate) { discard(part, meta) }
                }
                // Retry-After seconds or HTTP-date; longer advice is still subject to the
                // worker's slice and Android constraints rather than holding a foreground lease.
                if (attempt == 3) throw e
                val advice = (e as? Http)?.retryAfter?.let { value ->
                    value.toLongOrNull()?.coerceIn(0, 60) ?: runCatching {
                        val target = java.time.ZonedDateTime.parse(value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                        java.time.Duration.between(java.time.Instant.now(), target.toInstant()).seconds.coerceIn(0, 60)
                    }.getOrNull()
                } ?: 0L
                delay(maxOf(1L shl attempt, advice) * 1000)
            }
        }
        error("Transfer loop exhausted")
    }

    private suspend fun transfer(
        url: String, max: Int, part: File, meta: File, old: Partial?,
        progress: (Long, Long?) -> Unit, afterChunk: (Call, Long, Long?) -> Unit,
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
                            // Per-request cap + a bounded pool of six partials, even after long interruptions.
                            dir.listFiles()?.filter { it.name.startsWith("part-") && it != part }
                                ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach {
                                    discard(it, File(dir, "meta-" + it.name.removePrefix("part-")))
                                }
                        }
                        val buffer = ByteArray(32 * 1024)
                        var count = offset
                        progress(count, total)
                        // Truncate before writing a fresh validator so a process death cannot
                        // associate the new entity's validator with the previous entity's bytes.
                        val output = disk { java.io.FileOutputStream(part, offset > 0) }
                        try {
                            if (offset == 0L && total != null && total > 0 && tag != null) {
                                disk { atomicWrite(meta, "$total\n$tag".toByteArray()) }
                            }
                            body.byteStream().use { input ->
                                while (continuation.isActive) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    if (n > max - count) throw TooLarge()
                                    if (total != null && n > total - count) throw RangeMismatch()
                                    disk { output.write(buffer, 0, n) }
                                    count += n
                                    progress(count, total)
                                    afterChunk(call, count, total)
                                }
                            }
                        } catch (e: IOException) {
                            if (e !is TooLarge && e !is RangeMismatch && continuation.isActive) progress(count, total)
                            throw e
                        } finally {
                            disk { output.close() }
                        }
                        if (!continuation.isActive) throw kotlinx.coroutines.CancellationException()
                        if (total != null && count != total) throw EOFException("Incomplete MAST response")
                        if (count == 0L) throw EOFException("Empty MAST response")
                        val bytes = disk { part.readBytes() }
                        if (bytes.size.toLong() != count) throw LocalStorage(EOFException("Staging file size changed"))
                        discard(part, meta)
                        progress(count, total ?: count)
                        Result.Data(bytes)
                    } }
                }
                if (continuation.isActive) continuation.resumeWith(result)
            }
        })
    }

    private fun previous(part: File, meta: File, max: Int): Partial? {
        val candidate = runCatching {
            if (meta.length() !in 4L..1024L) return@runCatching null
            val fields = meta.readLines()
            val length = fields.firstOrNull()?.toLongOrNull() ?: return@runCatching null
            val tag = fields.getOrNull(1)?.takeIf(::strongTag) ?: return@runCatching null
            val have = part.length()
            if (have <= 0 || have >= length || length > max) null else Partial(have, length, tag)
        }.getOrNull()
        if (candidate == null) discard(part, meta)
        return candidate
    }

    private fun discard(part: File, meta: File) = disk {
        // Remove the binding first. A stale validator must never survive replacement.
        Files.deleteIfExists(meta.toPath())
        Files.deleteIfExists(part.toPath())
    }

    companion object {
        internal fun strongTag(tag: String) = tag.length in 2..512 && tag.first() == '"' &&
            tag.last() == '"' && tag.substring(1, tag.lastIndex).none { it <= ' ' || it == '"' || it == '\u007f' }

        internal fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

        internal fun atomicWrite(file: File, bytes: ByteArray, prefix: ByteArray? = null) {
            val tmp = File(file.parentFile, "${file.name}.tmp")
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
