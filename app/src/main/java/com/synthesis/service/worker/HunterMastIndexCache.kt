package com.synthesis.service.worker

import java.io.File

/** Private, bounded by the fixed sector roster. Only parsed, complete MAST bodies are stored. */
internal class HunterMastIndexCache(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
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
