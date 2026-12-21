package com.synthesis.engine.xilon

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Immutable, SHA-256 chained pages in the app-private no-backup directory. */
internal class InternationalPageJournal(root: File, scope: String) {
    private val id = sha(scope.toByteArray(Charsets.UTF_8))
    private val folder = File(root, id.joinToString("") { "%02x".format(it.toInt() and 255) })
    private var parent = id
    private var index = 0

    data class Page(val request: String, val endpoint: String, val body: String, val checkedAt: Long)

    fun exists(): Boolean = file(0).isFile

    private fun file(number: Int) = File(folder, "$number.page")

    /** Replay acknowledged pages only. An invalid suffix is never mixed with new data. */
    fun replay(accept: (Page) -> Boolean) {
        parent = id
        index = 0
        while (file(index).isFile) {
            val f = file(index)
            val parsed = try {
                require(f.length() in 84..1_070_000L)
                val bytes = f.readBytes()
                val payload = bytes.copyOfRange(0, bytes.size - 32)
                val received = bytes.copyOfRange(payload.size, bytes.size)
                require(MessageDigest.isEqual(received, sha(payload)))
                val input = DataInputStream(ByteArrayInputStream(payload))
                require(input.readInt() == index)
                require(MessageDigest.isEqual(ByteArray(32).also(input::readFully), parent))
                val request = input.readUTF()
                val endpoint = input.readUTF()
                val time = input.readLong()
                require(time > 0)
                val size = input.readInt()
                require(size in 0..1_048_576 && size == input.available())
                val body = ByteArray(size).also(input::readFully).toString(Charsets.UTF_8)
                Page(request, endpoint, body, time) to received
            } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
            if (parsed == null || !accept(parsed.first)) {
                discardSuffix()
                break
            }
            parent = parsed.second
            index++
        }
        // Interrupted publication cannot leave a later page reachable across a missing record.
        discardSuffix()
    }

    private fun discardSuffix() {
        folder.listFiles()?.forEach { f ->
            val number = f.name.removeSuffix(".page").takeIf { f.name.endsWith(".page") }?.toIntOrNull()
            if (number != null && number >= index || f.name.endsWith(".tmp")) {
                if (!f.delete() && f.exists()) throw IOException("Cannot discard corrupt catalogue suffix")
            }
        }
    }

    fun preserveSuperseded() {
        if (folder.exists()) {
            val archive = File(folder.parentFile, folder.name + ".superseded-" + java.util.UUID.randomUUID())
            Files.move(folder.toPath(), archive.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        parent = id
        index = 0
    }

    fun append(page: Page) {
        val body = page.body.toByteArray(Charsets.UTF_8)
        require(body.size <= 1_048_576)
        Files.createDirectories(folder.toPath())
        if (folder.usableSpace < body.size + 64L * 1024 * 1024)
            throw IOException("Insufficient catalogue checkpoint storage")
        val buffer = ByteArrayOutputStream(body.size + 256)
        DataOutputStream(buffer).use {
            it.writeInt(index)
            it.write(parent)
            it.writeUTF(page.request)
            it.writeUTF(page.endpoint)
            it.writeLong(page.checkedAt)
            it.writeInt(body.size)
            it.write(body)
        }
        val payload = buffer.toByteArray()
        val digest = sha(payload)
        val tmp = File(folder, "$index.tmp")
        try {
            FileOutputStream(tmp).use {
                it.write(payload)
                it.write(digest)
                it.fd.sync()
            }
            Files.move(tmp.toPath(), file(index).toPath(), StandardCopyOption.ATOMIC_MOVE)
            parent = digest
            index++
        } finally {
            tmp.delete()
        }
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
}
