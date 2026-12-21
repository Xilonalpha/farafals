package com.synthesis.engine.xilon

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

/** Immutable, SHA-256 chained pages in the app-private no-backup directory. */
internal class InternationalPageJournal(root: File, scope: String) {
    private val id = sha(scope.toByteArray(Charsets.UTF_8))
    private val folder = File(root, id.joinToString("") { "%02x".format(it.toInt() and 255) })
    private var parent = id
    private var index = 0

    data class Page(val request: String, val endpoint: String, val body: String, val checkedAt: Long)

    fun exists(): Boolean = file(0).isFile

    private fun file(number: Int) = File(folder, "$number.page")

    /** Replay acknowledged pages only. Keep an invalid suffix outside the active journal. */
    fun replay(ensureActive: () -> Unit = {}, accept: (Page) -> Boolean) {
        parent = id
        index = 0
        while (file(index).isFile) {
            ensureActive()
            val f = file(index)
            val parsed = try {
                val listedLength = f.length()
                require(listedLength in FIXED_BYTES.toLong()..MAX_RECORD_BYTES.toLong())
                val bytes = DataInputStream(f.inputStream().buffered()).use { input ->
                    ByteArray(listedLength.toInt()).also {
                        input.readFully(it)
                        require(input.read() == -1)
                    }
                }
                val payload = bytes.copyOfRange(0, bytes.size - DIGEST_BYTES)
                val received = bytes.copyOfRange(payload.size, bytes.size)
                require(MessageDigest.isEqual(received, sha(payload)))
                val input = DataInputStream(ByteArrayInputStream(payload))
                require(input.readInt() == index)
                require(MessageDigest.isEqual(ByteArray(DIGEST_BYTES).also(input::readFully), parent))
                val request = input.readUTF()
                val endpoint = input.readUTF()
                val time = input.readLong()
                require(request.isNotBlank() && endpoint.isNotBlank() && time > 0)
                val size = input.readInt()
                require(size in 0..MAX_BODY_BYTES && size == input.available())
                val body = decodeUtf8(ByteArray(size).also(input::readFully))
                Page(request, endpoint, body, time) to received
            } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
            ensureActive()
            if (parsed == null || !accept(parsed.first)) break
            parent = parsed.second
            index++
        }
        ensureActive()
        retainSuffix(ensureActive)
    }

    private fun retentionFolder(kind: String): File =
        File(folder.parentFile, "${folder.name}.$kind-${UUID.randomUUID()}")

    private fun retainSuffix(ensureActive: () -> Unit) {
        if (!folder.exists()) return
        val files = checkNotNull(folder.listFiles()) { "Cannot inspect catalogue checkpoint" }
        val suffix = files.filter { f ->
            val number = f.name.removeSuffix(".page").takeIf { f.name.endsWith(".page") }?.toIntOrNull()
            (number != null && number >= index) || f.name.endsWith(".tmp")
        }
        if (suffix.isEmpty()) return
        val retained = retentionFolder("retained")
        Files.createDirectory(retained.toPath())
        for (f in suffix) {
            ensureActive()
            Files.move(f.toPath(), File(retained,f.name).toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
    }

    fun preserveSuperseded() {
        if (folder.exists()) {
            val archive = retentionFolder("superseded")
            Files.move(folder.toPath(), archive.toPath(), StandardCopyOption.ATOMIC_MOVE)
        }
        parent = id
        index = 0
    }

    /** Serialize and validate the same on-disk contract replay enforces. Never replace an accepted index. */
    fun append(page: Page) {
        require(page.body.length <= MAX_BODY_BYTES)
        val body = Charsets.UTF_8.newEncoder().encode(CharBuffer.wrap(page.body)).let { bytes ->
            require(bytes.remaining() <= MAX_BODY_BYTES)
            ByteArray(bytes.remaining()).also(bytes::get)
        }
        require(page.request.isNotBlank() && page.endpoint.isNotBlank() && page.checkedAt > 0)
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
        check(payload.size + DIGEST_BYTES <= MAX_RECORD_BYTES)
        val digest = sha(payload)
        Files.createDirectories(folder.toPath())
        if (folder.usableSpace < payload.size + DIGEST_BYTES + 64L * 1024 * 1024)
            throw IOException("Insufficient catalogue checkpoint storage")
        val target = file(index)
        // The caller holds the scope lock; fail closed if an un-replayed index is already present.
        if (target.exists()) throw IOException("Catalogue page already exists")
        val tmp = File(folder, "$index-${UUID.randomUUID()}.tmp")
        FileOutputStream(tmp).use {
            it.write(payload)
            it.write(digest)
            it.fd.sync()
        }
        // On failed publication the staging file is retained; the next replay quarantines it.
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        parent = digest
        index++
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    companion object {
        const val MAX_BODY_BYTES = 1_048_576
        private const val DIGEST_BYTES = 32
        // Int index + parent digest + two modified-UTF lengths + Long timestamp + Int body length + digest.
        private const val FIXED_BYTES = 4 + DIGEST_BYTES + 2 + 2 + 8 + 4 + DIGEST_BYTES
        private const val MAX_RECORD_BYTES = FIXED_BYTES + 2 * 65_535 + MAX_BODY_BYTES

        fun decodeUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
            .decode(ByteBuffer.wrap(bytes)).toString()
    }
}
