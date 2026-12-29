package com.synthesis.service.worker

import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.PlanetHunterPolicy

/** Private, bounded by the fixed sector roster. Only parsed, complete MAST bodies are stored. */
internal class HunterMastIndexCache(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
    data class Parsed(val products: Map<Long,HunterProduct>, val sha: String, val size: Long, val sourceUrl: String? = null, val retrievedAtMillis: Long? = null)

    private fun parse(input: java.io.InputStream, sector: Int, hash: String, length: Long,
                      sourceUrl: String?, retrievedAtMillis: Long?, active: () -> Unit): Parsed {
        val md = MessageDigest.getInstance("SHA-256")
        val rows = PlanetHunterPolicy.index(DigestInputStream(input,md).reader(Charsets.UTF_8),sector,active=active)
        require(md.digest().joinToString("") { "%02x".format(it) } == hash) { "Index digest mismatch" }
        return Parsed(rows,hash,length,sourceUrl,retrievedAtMillis)
    }

    private data class Header(val sha: String, val sourceUrl: String?, val retrievedAtMillis: Long?, val bytes: Int)

    private fun metadataHash(sha: String, url: String, atMillis: Long) =
        HunterResumableTransport.sha(("$sha V2 $url $atMillis").toByteArray(Charsets.US_ASCII))

    // Legacy envelopes contain just SHA256 + newline. For new downloads,
    // persist the exact source URL in the same atomic envelope as the bytes.
    private fun header(input: java.io.InputStream, sector: Int): Header? {
        val buf = java.io.ByteArrayOutputStream()
        while (buf.size() <= 256) {
            val b = input.read()
            if (b < 0 || b > 127) return null
            if (b == 10) {
                val fields = buf.toString(Charsets.US_ASCII.name()).split(' ')
                if (!fields[0].matches(Regex("[0-9a-f]{64}"))) return null
                if (fields.size == 1) return Header(fields[0],null,null,buf.size()+1)
                if (fields.size != 5 || fields[1] != "V2" ||
                    fields[2] !in HunterMastArchiveRoute.indexUrls(sector)) return null
                val at = fields[3].toLongOrNull()?.takeIf { it >= 0 } ?: return null
                if (fields[4] != metadataHash(fields[0],fields[2],at)) return null
                return Header(fields[0],fields[2],at,buf.size()+1)
            }
            buf.write(b)
        }
        return null
    }

    fun cached(sector: Int, active: () -> Unit): Parsed? {
        val f = file(sector)
        if (now() - f.lastModified() !in 0..TTL || f.length() < 66L) return null
        return try {
            f.inputStream().buffered().use { input ->
                val h = header(input,sector) ?: return null
                parse(input, sector, h.sha, f.length()-h.bytes, h.sourceUrl, h.retrievedAtMillis, active)
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    fun downloaded(sector: Int, f: File, hash: String, sourceUrl: String? = null, active: () -> Unit): Parsed {
        require(sourceUrl == null || sourceUrl in HunterMastArchiveRoute.indexUrls(sector))
        return f.inputStream().use { parse(it, sector, hash, f.length(), sourceUrl, sourceUrl?.let { now() }, active) }
    }

    /** Publish only after parsing. Failure to cache must leave the previous version intact. */
    fun store(sector: Int, source: File, parsed: Parsed, active: () -> Unit) {
        Files.createDirectories(dir.toPath())
        require(parsed.sourceUrl == null || parsed.sourceUrl in HunterMastArchiveRoute.indexUrls(sector))
        require((parsed.sourceUrl == null) == (parsed.retrievedAtMillis == null))
        val header = (parsed.sha + (parsed.sourceUrl?.let {
            val at = requireNotNull(parsed.retrievedAtMillis).also { require(it >= 0) }
            " V2 $it $at ${metadataHash(parsed.sha,it,at)}"
        } ?: "") + "\n").toByteArray(Charsets.US_ASCII)
        if (dir.usableSpace < parsed.size + header.size + 32L * 1024 * 1024) throw IOException("Index cache reserve")
        val tmp = Files.createTempFile(dir.toPath(), ".sector-$sector-", ".tmp").toFile()
        try {
            tmp.outputStream().use { out ->
                out.write(header)
                val md = MessageDigest.getInstance("SHA-256")
                DigestInputStream(source.inputStream(),md).use { input ->
                    val buf = ByteArray(65536)
                    while (true) {
                        active()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf,0,n)
                    }
                }
                if (md.digest().joinToString("") { "%02x".format(it) } != parsed.sha)
                    throw IOException("Source changed during cache write")
                out.fd.sync()
            }
            active()
            Files.move(tmp.toPath(),file(sector).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    fun read(sector: Int, max: Int): ByteArray? {
        val file = file(sector)
        val age = now() - file.lastModified()
        if (age !in 0..TTL || file.length() !in 66L..(max.toLong() + 257L)) return null
        return runCatching {
            java.io.DataInputStream(file.inputStream()).use { input ->
                val h = header(input,sector) ?: return@use null
                val size = file.length() - h.bytes
                if (size !in 1L..max.toLong()) return@use null
                val data = ByteArray(size.toInt())
                input.readFully(data)
                if (input.read() != -1) return@use null
                if (data.size in 1..max && h.sha == HunterResumableTransport.sha(data)) data else null
            }
        }.getOrNull()
    }

    fun writeValidated(sector: Int, body: ByteArray, sha: String) {
        if (dir.isDirectory || dir.mkdirs()) {
            HunterResumableTransport.atomicWrite(file(sector), body, (sha + "\n").toByteArray(Charsets.US_ASCII))
        }
    }

    fun invalidate(sector: Int) { file(sector).delete() }

    private fun file(sector: Int) = File(dir, "sector-$sector-v1")
    private companion object { const val TTL = 24 * 60 * 60 * 1000L }
}
