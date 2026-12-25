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

/** Exact first-maximum summary shared by legacy and disk checkpoints. */
internal class HunterScorePrefix(private val resolution: HunterBlsResolution = HunterBlsResolution.STANDARD) {
    var count: Int = 0
        private set
    private var bestIndex = -1
    private var bestScore = 0.0

    fun add(score: Double): Boolean {
        if (!score.isFinite() || score < 0.0) return false
        // Same strict > comparison as scanBoxLeastSquares: exact ties retain the earliest index.
        if (score > bestScore) {
            bestIndex = count
            bestScore = score
        }
        count++
        return true
    }

    fun agreesWith(peak: TessFitsLightCurveEngine.BlsPeak): Boolean {
        if (peak.index != bestIndex || peak.score.toRawBits() != bestScore.toRawBits()) return false
        return if (bestIndex < 0) peak.start == 0 && peak.width == 1 && peak.depth.toRawBits() == 0L
        else peak.start in 0 until resolution.phaseBins && peak.width in 1..resolution.maxWidthBins && peak.depth.isFinite() &&
            peak.depth > 0.0 && peak.depth < 1.0
    }

    companion object {
        fun legacyPeak(prefix: TessFitsLightCurveEngine.BlsPrefix): TessFitsLightCurveEngine.BlsPeak? {
            if (prefix.count !in 1..prefix.scores.size || prefix.bestIndex !in -1 until prefix.count) return null
            val summary = HunterScorePrefix()
            for (i in 0 until prefix.count) if (!summary.add(prefix.scores[i])) return null
            val winner = prefix.bestIndex
            return TessFitsLightCurveEngine.BlsPeak(winner, if (winner >= 0) prefix.scores[winner] else 0.0,
                prefix.bestStartBin, prefix.bestWidthBins, prefix.bestDepth).takeIf(summary::agreesWith)
        }
    }
}

/** A score file plus an atomic commit record. Uncommitted tails are never reused. */
internal class HunterFileSpectrum(
    private val manifest: File, private val key: ByteArray, private val grid: Int,
    legacy: TessFitsLightCurveEngine.BlsPrefix? = null,
    private val resolution: HunterBlsResolution = HunterBlsResolution.STANDARD,
    private val checkActive: () -> Unit = {},
) : TessFitsLightCurveEngine.BlsSpectrum, AutoCloseable {
    private val data = File(manifest.path + ".scores")
    private val crc = CRC32()
    private val pending = ByteBuffer.allocate(256 * 8)
    private var summary = HunterScorePrefix(resolution)
    override var count = 0
        private set
    override var peak = TessFitsLightCurveEngine.BlsPeak(-1, 0.0, 0, 1, 0.0)
        private set
    private val scores: RandomAccessFile
    private val dir = checkNotNull(manifest.parentFile)

    init {
        require(key.size == 32 && grid >= 2)
        require(resolution == HunterBlsResolution.STANDARD || legacy == null)
        Files.createDirectories(dir.toPath())
        checkActive()
        val valid = loadCommit()
        checkActive()
        if (!valid) {
            crc.reset()
            manifest.delete()
        }
        scores = RandomAccessFile(data, "rw")
        try {
            scores.setLength(count * 8L)
            scores.seek(count * 8L)
            if (count == 0 && legacy != null && legacy.count in 1..grid) {
                HunterScorePrefix.legacyPeak(legacy)?.let { accepted ->
                    repeat(legacy.count) {
                        if ((it and 2047) == 0) checkActive()
                        append(legacy.scores[it])
                    }
                    checkActive()
                    commit(legacy.count, accepted)
                }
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
        if (size !in 1..grid || data.length() < size * 8L || expectedCrc !in 0L..0xffffffffL) return false

        val proven = HunterScorePrefix(resolution)
        var remaining = size * 8L
        val block = ByteArray(16_384)
        val decoded = ByteBuffer.wrap(block)
        DataInputStream(BufferedInputStream(data.inputStream())).use { file ->
            while (remaining > 0) {
                checkActive()
                val n = minOf(remaining, block.size.toLong()).toInt() // aligned to 8 bytes
                file.readFully(block, 0, n)
                crc.update(block, 0, n)
                decoded.clear()
                decoded.limit(n)
                while (decoded.hasRemaining()) if (!proven.add(decoded.getDouble())) return false
                remaining -= n
            }
        }
        if (crc.value != expectedCrc || proven.count != size || !proven.agreesWith(candidate)) return false
        summary = proven
        count = size
        peak = candidate
        return true
    }

    override fun append(score: Double) {
        require(summary.count < grid && summary.add(score))
        pending.putDouble(score)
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
        require(count == summary.count && count > this.count && summary.agreesWith(peak)) {
            "BLS manifest peak disagrees with ordered score prefix"
        }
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

    /** Readback seal of the actual committed ordered score words, not a rescan
     * or proof that an initialized zero corresponds to an estimable box.
     * Partial prefixes deliberately have no completed score-order seal. */
    data class CompletedOrderEvidence(val evaluatedOrdinals: Int,
        val spectrumBytesSha256: String, val ordinalScoreSha256: String,
        val commitManifestSha256: String, val firstMaximumOrdinal: Int,
        val rawMaximumSignalResidue: Double)

    @Throws(java.io.IOException::class)
    fun completedOrderEvidence(checkReadback: () -> Unit = checkActive): CompletedOrderEvidence? {
        if (count != grid) { checkActive();return null }
        checkReadback()
        if (summary.count != count || pending.position() != 0 ||
            data.length() != count * 8L || manifest.length() != 108L)
            throw java.io.IOException("Complete score-order seal unavailable")
        val commit = ByteArray(108)
        DataInputStream(BufferedInputStream(manifest.inputStream())).use { file ->
            file.readFully(commit)
            if(file.read()!=-1)throw java.io.IOException("Complete grid commit length")
        }
        val payload = commit.copyOf(76)
        val header = DataInputStream(ByteArrayInputStream(payload))
        val storedKey = ByteArray(32).also(header::readFully)
        val storedGrid = header.readInt()
        val storedCount = header.readInt()
        val storedPeak = TessFitsLightCurveEngine.BlsPeak(header.readInt(),header.readDouble(),
            header.readInt(),header.readInt(),header.readDouble())
        val storedCrc = header.readLong()
        if (!MessageDigest.isEqual(commit.copyOfRange(76,108),sha(payload)) ||
            !storedKey.contentEquals(key) || storedGrid != grid || storedCount != count ||
            storedPeak != peak || storedCrc != crc.value)
            throw java.io.IOException("Complete score-order commit mismatch")
        val content = MessageDigest.getInstance("SHA-256")
        val ordered = MessageDigest.getInstance("SHA-256")
        ordered.update("HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n".toByteArray(Charsets.UTF_8))
        ordered.update(key)
        ordered.update(ByteBuffer.allocate(4).putInt(grid).array())
        val verified = HunterScorePrefix(resolution)
        val checkedCrc = CRC32()
        val block = ByteArray(16_384)
        val decoded = ByteBuffer.wrap(block)
        val item = ByteBuffer.allocate(12)
        var remaining = count * 8L
        DataInputStream(BufferedInputStream(data.inputStream())).use { file ->
            while (remaining > 0) {
                checkReadback()
                val length = minOf(remaining,block.size.toLong()).toInt()
                file.readFully(block,0,length)
                content.update(block,0,length)
                checkedCrc.update(block,0,length)
                decoded.clear()
                decoded.limit(length)
                while(decoded.hasRemaining()) {
                    val bits = decoded.getLong()
                    item.clear()
                    item.putInt(verified.count).putLong(bits)
                    ordered.update(item.array())
                    if (!verified.add(Double.fromBits(bits)))
                        throw java.io.IOException("Invalid committed score word")
                }
                remaining -= length
            }
            if (file.read() != -1) throw java.io.IOException("Unexpected score suffix")
        }
        checkReadback()
        if (verified.count != count || !verified.agreesWith(peak) || checkedCrc.value != storedCrc)
            throw java.io.IOException("Completed ordered spectrum failed readback")
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
        return CompletedOrderEvidence(count,hex(content.digest()),hex(ordered.digest()),
            hex(sha(commit)),peak.index,peak.score)
    }


    /** Independent retained bytes: exact 108-byte committed manifest followed
     * by all big-endian score words. No inferred or reconstructed score values. */
    data class CompletedOrderArchive(val identitySha256: String, val bytes: Long)

    @Throws(java.io.IOException::class)
    fun archiveCompletedOrder(root: File, evidence: CompletedOrderEvidence,
        checkSpace: (Long) -> Unit = {}, checkReadback: () -> Unit = checkActive): CompletedOrderArchive {
        require(count == grid && evidence.evaluatedOrdinals == grid)
        val descriptor = archiveDescriptor(evidence)
        val destination = archivePath(root, descriptor)
        val parent = checkNotNull(destination.parent)
        Files.createDirectories(parent)
        val partial = parent.resolve(destination.fileName.toString() + ".part")
        fun verifyStored(): CompletedOrderArchive =
            verifyCompletedOrderArchive(root,key,grid,resolution,evidence,checkReadback)
        if (Files.exists(destination, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            val result = verifyStored()
            // A crash after publication may leave only an uncommitted copy.
            Files.deleteIfExists(partial)
            return result
        }
        checkReadback()
        if (manifest.length() != 108L || data.length() != grid * 8L)
            throw java.io.IOException("Archive source length changed after seal")
        if (Files.exists(partial,java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
            !Files.isRegularFile(partial,java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw java.io.IOException("Invalid retained-grid partial type")
        // Resume by reading the actual committed source and comparing the
        // existing partial prefix, never trusting the length or stale bytes.
        // Partial bytes are disposable copies; the original checkpoint stays.
        RandomAccessFile(partial.toFile(),"rw").use { out ->
            try {
                if (out.length() > descriptor.bytes) out.setLength(0)
                val existing = out.length()
                checkSpace(descriptor.bytes - existing)
                val block = ByteArray(16_384)
                val compared = ByteArray(block.size)
                var position = 0L
                var matchingPrefix = true
                fun accept(buffer: ByteArray, length: Int) {
                    checkReadback()
                    out.seek(position)
                    if (matchingPrefix && position+length <= existing) {
                        out.readFully(compared,0,length)
                        if ((0 until length).all { compared[it]==buffer[it] }) {
                            position += length
                            return
                        }
                    }
                    if (matchingPrefix) {
                        // Only the uncommitted copied suffix can be discarded.
                        out.setLength(position)
                        checkSpace(descriptor.bytes-position)
                        matchingPrefix=false
                    }
                    out.seek(position)
                    out.write(buffer,0,length)
                    position += length
                }
                DataInputStream(BufferedInputStream(manifest.inputStream())).use { input ->
                    input.readFully(block,0,108)
                    if(input.read()!=-1)throw java.io.IOException("Archive manifest length")
                    accept(block,108)
                }
                DataInputStream(BufferedInputStream(data.inputStream())).use { input ->
                    var left=grid*8L
                    while(left>0) {
                        val n=minOf(left,block.size.toLong()).toInt()
                        input.readFully(block,0,n)
                        accept(block,n)
                        left-=n
                    }
                    if(input.read()!=-1)throw java.io.IOException("Archive score suffix")
                }
                if(position!=descriptor.bytes || out.length()!=descriptor.bytes)
                    throw java.io.IOException("Incomplete retained-grid copy")
            } finally {
                // A normal cancellation/yield preserves the verified-prefix
                // copy. Process death is handled by byte comparison on retry.
                out.fd.sync()
            }
        }
        verifyArchivedBytes(partial,key,grid,resolution,evidence,checkReadback)
        checkReadback()
        // The survey worker already serializes execution with its mutex.
        // A preexisting content-address is never rewritten.
        if (!Files.exists(destination,java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Files.move(partial,destination,StandardCopyOption.ATOMIC_MOVE)
        }
        val result=verifyStored()
        Files.deleteIfExists(partial)
        return result
    }

    companion object {
        private fun archiveHex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
        private fun archiveSha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)

        fun archiveDescriptor(evidence:CompletedOrderEvidence):CompletedOrderArchive {
            require(evidence.evaluatedOrdinals>=2 && listOf(evidence.commitManifestSha256,
                evidence.spectrumBytesSha256,evidence.ordinalScoreSha256).all{it.matches(Regex("[0-9a-f]{64}"))})
            val id=archiveHex(archiveSha(("HUNTER_BLS_RETAINED_RAW_V1\n"+
                evidence.commitManifestSha256+"\n"+evidence.spectrumBytesSha256).toByteArray(Charsets.UTF_8)))
            return CompletedOrderArchive(id,108L+8L*evidence.evaluatedOrdinals)
        }

        private fun archivePath(root:File,descriptor:CompletedOrderArchive)=root.toPath()
            .resolve("ordered-grid-v1").resolve(descriptor.identitySha256.take(2))
            .resolve(descriptor.identitySha256+".bin")

        /** Works after the target checkpoint directory has been deleted.
         * Independently verifies original manifest/SHA/CRC, exact ordered
         * words, winning ordinal and raw score bits against the producer seal.
         * This is byte custody, not an independent reconstruction of the search. */
        @Throws(java.io.IOException::class)
        fun verifyCompletedOrderArchive(root:File,key:ByteArray,grid:Int,
            resolution:HunterBlsResolution,evidence:CompletedOrderEvidence,
            checkReadback:()->Unit={}):CompletedOrderArchive {
            require(key.size==32 && grid==evidence.evaluatedOrdinals)
            val descriptor=archiveDescriptor(evidence)
            verifyArchivedBytes(archivePath(root,descriptor),key,grid,resolution,evidence,checkReadback)
            return descriptor
        }

        private fun verifyArchivedBytes(path:java.nio.file.Path,key:ByteArray,grid:Int,
            resolution:HunterBlsResolution,evidence:CompletedOrderEvidence,checkReadback:()->Unit) {
            checkReadback()
            val descriptor=archiveDescriptor(evidence)
            if(!Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS) ||
                Files.size(path)!=descriptor.bytes)throw java.io.IOException("Missing or invalid ordered-grid archive length")
            DataInputStream(BufferedInputStream(Files.newInputStream(path))).use { file ->
                val commit=ByteArray(108).also(file::readFully)
                val payload=commit.copyOf(76)
                if(archiveHex(archiveSha(commit))!=evidence.commitManifestSha256 ||
                    !MessageDigest.isEqual(commit.copyOfRange(76,108),archiveSha(payload)))
                    throw java.io.IOException("Retained-grid manifest digest")
                val header=DataInputStream(ByteArrayInputStream(payload))
                val storedKey=ByteArray(32).also(header::readFully)
                val storedGrid=header.readInt()
                val storedCount=header.readInt()
                val peak=TessFitsLightCurveEngine.BlsPeak(header.readInt(),header.readDouble(),
                    header.readInt(),header.readInt(),header.readDouble())
                val expectedCrc=header.readLong()
                if(!storedKey.contentEquals(key)||storedGrid!=grid||storedCount!=grid||
                    expectedCrc !in 0L..0xffffffffL||peak.index!=evidence.firstMaximumOrdinal||
                    peak.score.toRawBits()!=evidence.rawMaximumSignalResidue.toRawBits())
                    throw java.io.IOException("Retained-grid manifest identity")
                val content=MessageDigest.getInstance("SHA-256")
                val ordered=MessageDigest.getInstance("SHA-256")
                ordered.update("HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n".toByteArray(Charsets.UTF_8))
                ordered.update(key)
                ordered.update(ByteBuffer.allocate(4).putInt(grid).array())
                val checkedCrc=CRC32()
                val prefix=HunterScorePrefix(resolution)
                val block=ByteArray(16_384)
                val decoded=ByteBuffer.wrap(block)
                val item=ByteBuffer.allocate(12)
                var remaining=grid*8L
                while(remaining>0){
                    checkReadback()
                    val length=minOf(remaining,block.size.toLong()).toInt()
                    file.readFully(block,0,length)
                    content.update(block,0,length)
                    checkedCrc.update(block,0,length)
                    decoded.clear()
                    decoded.limit(length)
                    while(decoded.hasRemaining()){
                        val bits=decoded.getLong()
                        item.clear()
                        item.putInt(prefix.count).putLong(bits)
                        ordered.update(item.array())
                        if(!prefix.add(Double.fromBits(bits)))throw java.io.IOException("Retained invalid score word")
                    }
                    remaining-=length
                }
                checkReadback()
                if(file.read()!=-1||prefix.count!=grid||!prefix.agreesWith(peak)||checkedCrc.value!=expectedCrc||
                    archiveHex(content.digest())!=evidence.spectrumBytesSha256||
                    archiveHex(ordered.digest())!=evidence.ordinalScoreSha256)
                    throw java.io.IOException("Retained-grid CRC/order/SHA mismatch")
            }
        }
    }

    override fun close() = scores.close()

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
}
