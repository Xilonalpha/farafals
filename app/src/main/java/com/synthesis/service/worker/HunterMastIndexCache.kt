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
    data class Parsed(val products: Map<Long,HunterProduct>, val sha: String, val size: Long)

    private fun parse(input: java.io.InputStream, sector: Int, hash: String, length: Long,
                      active: () -> Unit): Parsed {
        val md = MessageDigest.getInstance("SHA-256")
        val rows = PlanetHunterPolicy.index(DigestInputStream(input,md).reader(Charsets.UTF_8),sector,active=active)
        require(md.digest().joinToString("") { "%02x".format(it) } == hash) { "Index digest mismatch" }
        return Parsed(rows,hash,length)
    }

    fun cached(sector: Int, active: () -> Unit): Parsed? {
        val f = file(sector)
        if (now() - f.lastModified() !in 0..TTL || f.length() < 66L) return null
        return try {
            java.io.DataInputStream(f.inputStream()).use { input ->
                val header = ByteArray(65)
                input.readFully(header)
                if (header.last() != 10.toByte()) return null
                parse(input, sector, String(header,0,64,Charsets.US_ASCII), f.length()-65, active)
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    fun downloaded(sector: Int, f: File, hash: String, active: () -> Unit): Parsed =
        f.inputStream().use { parse(it, sector, hash, f.length(), active) }

    /** Publish only after parsing. Failure to cache must leave the previous version intact. */
    fun store(sector: Int, source: File, parsed: Parsed, active: () -> Unit) {
        Files.createDirectories(dir.toPath())
        if (dir.usableSpace < parsed.size + 65 + 32L * 1024 * 1024) throw IOException("Index cache reserve")
        val tmp = Files.createTempFile(dir.toPath(), ".sector-$sector-", ".tmp").toFile()
        try {
            tmp.outputStream().use { out ->
                out.write((parsed.sha + "\n").toByteArray(Charsets.US_ASCII))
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
        if (age !in 0..TTL || file.length() !in 66L..(max.toLong() + 65L)) return null
        return runCatching {
            java.io.DataInputStream(file.inputStream()).use { input ->
                val header = ByteArray(65)
                input.readFully(header)
                val expected = header.toString(Charsets.US_ASCII)
                val data = ByteArray((file.length() - 65L).coerceIn(0L, max.toLong()).toInt())
                input.readFully(data)
                if (input.read() != -1) return@use null
                if (data.size in 1..max && expected == HunterResumableTransport.sha(data) + "\n") data else null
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
