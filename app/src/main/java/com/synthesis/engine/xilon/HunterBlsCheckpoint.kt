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
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Only byte-identical folded input and exactly the same logarithmic grid may reuse powers. */
internal class HunterBlsCheckpoint(private val file: File) {
    companion object {
        const val VERSION = "hunter-bls-prefix-v1"
        const val MAX_POINTS = 65_536
        fun identity(inputId: String, pass: Int, minimum: Double, maximum: Double,
                     grid: Int, rows: List<RawFitsCadence>): ByteArray {
            val sha = MessageDigest.getInstance("SHA-256")
            DataOutputStream(DigestOutputStream(object : java.io.OutputStream() {
                override fun write(b: Int) = Unit
                override fun write(b: ByteArray, off: Int, len: Int) = Unit
            }, sha)).use { out ->
                out.writeUTF(VERSION)
                out.writeUTF(inputId)
                out.writeInt(pass)
                out.writeDouble(minimum)
                out.writeDouble(maximum)
                out.writeInt(grid)
                out.writeInt(rows.size)
                rows.forEach { row ->
                    out.writeDouble(row.btjd)
                    out.writeDouble(row.detrendedFlux)
                    out.writeBoolean(row.fluxError != null)
                    if (row.fluxError != null) out.writeDouble(row.fluxError)
                }
            }
            return sha.digest()
        }
    }

    fun load(key: ByteArray, grid: Int): TessFitsLightCurveEngine.BlsPrefix? {
        val n = file.length()
        if (n !in 92L..(92L + MAX_POINTS * 8L)) return null
        return try {
            val bytes = file.readBytes()
            val payload = bytes.copyOfRange(0, bytes.size - 32)
            val actual = MessageDigest.getInstance("SHA-256").digest(payload)
            if (!MessageDigest.isEqual(bytes.copyOfRange(payload.size, bytes.size), actual)) return null
            DataInputStream(ByteArrayInputStream(payload)).use { data ->
                val savedKey = ByteArray(32).also(data::readFully)
                if (!MessageDigest.isEqual(savedKey, key) || data.readInt() != grid) return null
                val count = data.readInt()
                val best = data.readInt()
                val start = data.readInt()
                val width = data.readInt()
                val depth = data.readDouble()
                if (count !in 1..grid || best !in -1 until count || start !in 0..255 ||
                    width !in 1..25 || !depth.isFinite() || depth !in 0.0..1.0 ||
                    data.available() != count * 8) return null
                val scores = DoubleArray(count) { data.readDouble() }
                if (scores.any { !it.isFinite() || it < 0 } ||
                    scores.indices.fold(-1) { winner, i ->
                        if (scores[i] > (if (winner < 0) 0.0 else scores[winner])) i else winner
                    } != best || ((best < 0) != (depth == 0.0))) return null
                TessFitsLightCurveEngine.BlsPrefix(count, scores, best, start, width, depth)
            }
        } catch (_: IOException) {
            null
        }
    }

    fun save(key: ByteArray, grid: Int, prefix: TessFitsLightCurveEngine.BlsPrefix) {
        require(key.size == 32 && grid in 2..MAX_POINTS && prefix.count in 1..grid)
        val buffer = ByteArrayOutputStream(92 + prefix.count * 8)
        DataOutputStream(buffer).use { data ->
            data.write(key)
            data.writeInt(grid)
            data.writeInt(prefix.count)
            data.writeInt(prefix.bestIndex)
            data.writeInt(prefix.bestStartBin)
            data.writeInt(prefix.bestWidthBins)
            data.writeDouble(prefix.bestDepth)
            repeat(prefix.count) { data.writeDouble(prefix.scores[it]) }
        }
        val payload = buffer.toByteArray()
        val parent = checkNotNull(file.parentFile)
        if (!parent.mkdirs() && !parent.isDirectory) throw IOException("Cannot create BLS checkpoint directory")
        val tmp = File(parent, file.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(payload)
                out.write(MessageDigest.getInstance("SHA-256").digest(payload))
                out.fd.sync()
            }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }
}
