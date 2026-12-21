package com.synthesis.engine.xilon

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.CRC32

/** A score file plus an atomic commit record. Uncommitted tails are never reused. */
internal class HunterFileSpectrum(
    private val manifest: File, private val key: ByteArray, private val grid: Int,
    legacy: TessFitsLightCurveEngine.BlsPrefix? = null,
) : TessFitsLightCurveEngine.BlsSpectrum, AutoCloseable {
    private val data = File(manifest.path + ".scores")
    private val crc = CRC32()
    private val pending = ByteBuffer.allocate(256 * 8)
    private var appended = 0
    override var count = 0
        private set
    override var peak = TessFitsLightCurveEngine.BlsPeak(-1, 0.0, 0, 1, 0.0)
        private set
    private val scores: RandomAccessFile
    private val dir = checkNotNull(manifest.parentFile)

    init {
        require(key.size == 32 && grid >= 2)
        Files.createDirectories(dir.toPath())
        val valid = loadCommit()
        if (!valid) manifest.delete()
        scores = RandomAccessFile(data, "rw")
        try {
            scores.setLength(count * 8L)
            scores.seek(count * 8L)
            appended = count
            if (count == 0 && legacy != null) {
                repeat(legacy.count) { append(legacy.scores[it]) }
                val best = legacy.bestIndex
                commit(legacy.count, TessFitsLightCurveEngine.BlsPeak(best,
                    if (best >= 0) legacy.scores[best] else 0.0,
                    legacy.bestStartBin, legacy.bestWidthBins, legacy.bestDepth))
            }
        } catch (e: Exception) {
            scores.close()
            throw e
        }
    }

    private fun loadCommit(): Boolean {
        if (manifest.length() != 108L) return false
        val bytes = manifest.readBytes()
        if (bytes.size != 108) return false
        val payload = bytes.copyOf(76)
        if (!MessageDigest.isEqual(bytes.copyOfRange(76, 108), sha(payload))) return false
        val input = DataInputStream(ByteArrayInputStream(payload))
        val storedKey = ByteArray(32).also(input::readFully)
        if (!MessageDigest.isEqual(storedKey, key) || input.readInt() != grid) return false
        val size = input.readInt()
        val candidate = TessFitsLightCurveEngine.BlsPeak(input.readInt(), input.readDouble(), input.readInt(),
            input.readInt(), input.readDouble())
        val expectedCrc = input.readLong()
        if (size !in 1..grid || data.length() < size * 8L ||
            candidate.index !in -1 until size || candidate.start !in 0..255 || candidate.width !in 1..25 ||
            !candidate.score.isFinite() || candidate.score < 0 || !candidate.depth.isFinite() ||
            candidate.depth !in 0.0..1.0) return false

        var remaining = size * 8L
        data.inputStream().buffered().use { file ->
            val block = ByteArray(16_384)
            while (remaining > 0) {
                val n = file.read(block, 0, minOf(remaining, block.size.toLong()).toInt())
                if (n <= 0) return false
                crc.update(block, 0, n)
                remaining -= n
            }
        }
        if (crc.value != expectedCrc) {
            crc.reset()
            return false
        }
        count = size
        peak = candidate
        return true
    }

    override fun append(score: Double) {
        require(score.isFinite() && score >= 0 && appended < grid)
        pending.putDouble(score)
        appended++
        if (!pending.hasRemaining()) flush()
    }

    private fun flush() {
        val n = pending.position()
        if (n == 0) return
        scores.write(pending.array(), 0, n)
        crc.update(pending.array(), 0, n)
        pending.clear()
    }

    override fun commit(count: Int, peak: TessFitsLightCurveEngine.BlsPeak) {
        require(count == appended && count > this.count)
        flush()
        scores.fd.sync()
        val bytes = ByteArrayOutputStream(76)
        DataOutputStream(bytes).use { out ->
            out.write(key)
            out.writeInt(grid)
            out.writeInt(count)
            out.writeInt(peak.index)
            out.writeDouble(peak.score)
            out.writeInt(peak.start)
            out.writeInt(peak.width)
            out.writeDouble(peak.depth)
            out.writeLong(crc.value)
        }
        val payload = bytes.toByteArray()
        val tmp = File(manifest.path + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(payload)
                out.write(sha(payload))
                out.fd.sync()
            }
            Files.move(tmp.toPath(), manifest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            this.count = count
            this.peak = peak
        } finally {
            tmp.delete()
        }
    }

    override fun replay(accept: (Double) -> Unit) {
        DataInputStream(BufferedInputStream(data.inputStream())).use { input ->
            repeat(count) { accept(input.readDouble()) }
        }
    }

    override fun close() = scores.close()

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
}
