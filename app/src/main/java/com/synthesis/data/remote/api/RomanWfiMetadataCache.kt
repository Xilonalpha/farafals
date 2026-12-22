package com.synthesis.data.remote.api

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Only the last valid metadata page, not observation products. Cache never advances a science cursor. */
internal class RomanWfiMetadataCache(private val file: File) {
    companion object {
        private const val VERSION = "SINTESYS-ROMAN-METADATA-2"
        private const val LIMIT = 512 * 1024
    }

    /** Local envelope integrity, not a provider signature. Bind the acquisition
     * receipt to the exact response and query, not only the payload bytes. */
    private fun digest(program:Int,offset:Int,limit:Int,utc:String,response:ByteArray):ByteArray {
        val header=ByteArrayOutputStream()
        DataOutputStream(header).use {
            it.writeUTF(VERSION); it.writeInt(program); it.writeInt(offset); it.writeInt(limit)
            it.writeUTF(utc); it.writeInt(response.size)
        }
        return MessageDigest.getInstance("SHA-256").apply {
            update(header.toByteArray()); update(response)
        }.digest()
    }

    fun save(page: RomanWfiArchive.Page, response: ByteArray) {
        require(page.locality == "LIVE" && response.size in 1..LIMIT)
        require(RomanWfiArchive.parse(response,page.program,page.offset,page.limit,page.retrievedAtUtc)==page) {
            "Roman metadata receipt does not match response"
        }
        val parent = checkNotNull(file.absoluteFile.parentFile)
        if (!parent.isDirectory && !parent.mkdirs()) throw java.io.IOException("No Roman cache directory")
        val pending = File.createTempFile("roman-wfi-", ".part", parent)
        try {
            FileOutputStream(pending).use { raw ->
                val out = DataOutputStream(raw.buffered())
                out.writeUTF(VERSION)
                out.writeInt(page.program); out.writeInt(page.offset); out.writeInt(page.limit)
                out.writeUTF(page.retrievedAtUtc)
                out.write(digest(page.program,page.offset,page.limit,page.retrievedAtUtc,response))
                out.writeInt(response.size)
                out.write(response)
                out.flush()
                raw.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    fun read(program: Int, offset: Int, limit: Int): RomanWfiArchive.Page? = runCatching {
        require(file.length() in 1..(LIMIT.toLong() + 1024))
        DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readUTF() == VERSION)
            if (input.readInt() != program || input.readInt() != offset || input.readInt() != limit) return null
            val utc = input.readUTF()
            val sha = ByteArray(32).also { input.readFully(it) }
            val bytes = ByteArray(input.readInt().also { require(it in 1..LIMIT) }).also { input.readFully(it) }
            require(input.read() == -1)
            require(MessageDigest.isEqual(sha, digest(program,offset,limit,utc,bytes)))
            RomanWfiArchive.parse(bytes, program, offset, limit, utc).copy(locality = "CACHE")
        }
    }.getOrNull()
}
