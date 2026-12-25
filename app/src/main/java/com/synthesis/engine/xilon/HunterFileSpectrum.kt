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
    private var windowJournal: WindowStatusJournal?=null
    override val recordsWindowCounts:Boolean get()=windowJournal!=null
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
            try{windowJournal?.close()}finally{scores.close()}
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

    override fun append(score: Double)=appendStatus(score,-1,-1,-1)

    override fun appendWindowCounts(score:Double,finite:Int,nonrepresentable:Int,arithmeticInvalid:Boolean)=
        appendStatus(score,finite,nonrepresentable,if(arithmeticInvalid)1 else 0)

    private fun appendStatus(score:Double,finite:Int,nonrep:Int,flag:Int) {
        require(summary.count < grid && summary.add(score))
        pending.putDouble(score)
        if (!pending.hasRemaining()) flush()
        windowJournal?.append(score,finite,nonrep,flag)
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
        val scoreCommit=payload+sha(payload)
        // Publish the status commit first; only the atomically selected score
        // manifest activates a matching status prefix after restart.
        windowJournal?.stage(scoreCommit,count)
        val tmp = File(manifest.path + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(scoreCommit)
                out.fd.sync()
            }
            Files.move(tmp.toPath(), manifest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            this.count = count
            this.peak = peak
            windowJournal?.acceptPublished()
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
        copyExactArchiveParts(partial,manifest,108,data,grid*8L,descriptor.bytes,checkSpace,checkReadback)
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

    /** Shared bounded copying; a partial copy is never authoritative. */
    private fun copyExactArchiveParts(partial:java.nio.file.Path,first:File,firstBytes:Int,
        second:File,secondBytes:Long,totalBytes:Long,checkSpace:(Long)->Unit,checkReadback:()->Unit) {
        require(firstBytes in 1..16_384 && secondBytes>=0 && totalBytes==firstBytes.toLong()+secondBytes)
        if(!Files.isRegularFile(first.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)||
            !Files.isRegularFile(second.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)||
            first.length()!=firstBytes.toLong()||second.length()!=secondBytes)
            throw java.io.IOException("Archive source type or length changed")
        if(Files.exists(partial,java.nio.file.LinkOption.NOFOLLOW_LINKS)&&
            !Files.isRegularFile(partial,java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw java.io.IOException("Invalid retained archive partial type")
        java.nio.channels.FileChannel.open(partial,java.nio.file.StandardOpenOption.READ,
            java.nio.file.StandardOpenOption.WRITE,java.nio.file.StandardOpenOption.CREATE,
            java.nio.file.LinkOption.NOFOLLOW_LINKS).use { out ->
            try {
                if (out.size() > totalBytes) out.truncate(0)
                val existing = out.size()
                checkSpace(totalBytes - existing)
                val block = ByteArray(16_384)
                val compared = ByteArray(block.size)
                var position = 0L
                var matchingPrefix = true
                fun accept(buffer: ByteArray, length: Int) {
                    checkReadback()
                    out.position(position)
                    if (matchingPrefix && position+length <= existing) {
                        val target=ByteBuffer.wrap(compared,0,length)
                        while(target.hasRemaining())if(out.read(target)<=0)
                            throw java.io.IOException("Archive partial prefix read incomplete")
                        if ((0 until length).all { compared[it]==buffer[it] }) {
                            position += length
                            return
                        }
                    }
                    if (matchingPrefix) {
                        // Only the uncommitted copied suffix can be discarded.
                        out.truncate(position)
                        checkSpace(totalBytes-position)
                        matchingPrefix=false
                    }
                    out.position(position)
                    val source=ByteBuffer.wrap(buffer,0,length)
                    while(source.hasRemaining())if(out.write(source)<=0)
                        throw java.io.IOException("Archive partial copy made no progress")
                    position += length
                }
                DataInputStream(BufferedInputStream(Files.newInputStream(first.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))).use { input ->
                    input.readFully(block,0,firstBytes)
                    if(input.read()!=-1)throw java.io.IOException("Archive manifest length")
                    accept(block,firstBytes)
                }
                DataInputStream(BufferedInputStream(Files.newInputStream(second.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))).use { input ->
                    var left=secondBytes
                    while(left>0) {
                        val n=minOf(left,block.size.toLong()).toInt()
                        input.readFully(block,0,n)
                        accept(block,n)
                        left-=n
                    }
                    if(input.read()!=-1)throw java.io.IOException("Archive score suffix")
                }
                if(position!=totalBytes || out.size()!=totalBytes)
                    throw java.io.IOException("Incomplete retained-grid copy")
            } finally {
                // A normal cancellation/yield preserves the verified-prefix
                // copy. Process death is handled by byte comparison on retry.
                out.force(true)
            }
        }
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

        fun windowStatusArchiveDescriptor(ordered:CompletedOrderEvidence,
            evidence:WindowCountEvidence):CompletedWindowStatusArchive {
            require(evidence.evaluatedOrdinals==ordered.evaluatedOrdinals&&
                evidence.scoreManifestSha256==ordered.commitManifestSha256&&
                listOf(evidence.statusOrderSha256,evidence.statusCommitSha256,evidence.statusBytesSha256)
                    .all{it.matches(Regex("[0-9a-f]{64}"))})
            val partition=listOf(evidence.positiveFiniteOrdinals,evidence.estimableZeroOrdinals,
                evidence.noEstimableWindowOrdinals,evidence.untrustworthyOrdinals,evidence.unknownOrdinals)
            require(partition.all{it>=0}&&partition.sumOf{it.toLong()}==evidence.evaluatedOrdinals.toLong()&&
                listOf(evidence.arithmeticInvalidOrdinals,evidence.nonrepresentableWindowOrdinals,
                    evidence.inconsistentPositiveOrdinals).all{it in 0..evidence.untrustworthyOrdinals}&&
                evidence.finiteInformationWindows>=0&&evidence.nonrepresentableWindows>=0)
            val scoreArchive=archiveDescriptor(ordered)
            val id=archiveHex(archiveSha(("HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n"+
                scoreArchive.identitySha256+"\n"+evidence.statusCommitSha256+"\n"+evidence.statusBytesSha256)
                .toByteArray(Charsets.UTF_8)))
            return CompletedWindowStatusArchive(id,104L+12L*evidence.evaluatedOrdinals,
                scoreArchive.identitySha256,evidence.statusCommitSha256,evidence.statusBytesSha256)
        }

        private fun windowStatusArchivePath(root:File,descriptor:CompletedWindowStatusArchive)=root.toPath()
            .resolve("ordered-window-counts-v1").resolve(descriptor.identitySha256.take(2))
            .resolve(descriptor.identitySha256+".bin")

        /** Reopen exact status and existing score archives, after checkpoint
         * deletion if needed. No backfill or calibrated statistic. */
        @Throws(java.io.IOException::class)
        fun verifyCompletedWindowStatusArchive(root:File,key:ByteArray,grid:Int,resolution:HunterBlsResolution,
            ordered:CompletedOrderEvidence,evidence:WindowCountEvidence,checkReadback:()->Unit={}):CompletedWindowStatusArchive {
            require(key.size==32&&grid==ordered.evaluatedOrdinals)
            val descriptor=windowStatusArchiveDescriptor(ordered,evidence)
            // Independently verify the existing full score seal as well,
            // including ordered ordinal hash, CRC and first-maximum geometry.
            verifyCompletedOrderArchive(root,key,grid,resolution,ordered,checkReadback)
            WindowStatusJournal.verifyArchived(windowStatusArchivePath(root,descriptor),
                archivePath(root,archiveDescriptor(ordered)),key,grid,resolution,ordered,evidence,checkReadback)
            return descriptor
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


    /** Research-only per-ordinal window information checkpoint. The existing
     * score manifest and raw score bytes remain byte-for-byte unchanged.
     * Each new status commit is bound to the exact prospective score manifest
     * digest and published before that score manifest becomes authoritative.
     * A stale status suffix is never considered a committed prefix. */
    data class WindowCountEvidence(val evaluatedOrdinals: Int,
        val statusOrderSha256: String, val scoreManifestSha256: String,
        val positiveFiniteOrdinals: Int, val estimableZeroOrdinals: Int,
        val noEstimableWindowOrdinals: Int, val untrustworthyOrdinals: Int,
        val unknownOrdinals: Int,
        // These reason counts may overlap; the five categories above form
        // a disjoint ordinal partition, and their sum is evaluatedOrdinals.
        val arithmeticInvalidOrdinals: Int, val nonrepresentableWindowOrdinals: Int,
        val inconsistentPositiveOrdinals: Int, val finiteInformationWindows: Long,
        val nonrepresentableWindows: Long, val statusBytesSha256:String,
        val statusCommitSha256:String) {
        // Explicitly a checkpoint proof, not an archived family maximum.
        val allOrdinalsStatusKnownAndArithmeticValid get() =
            unknownOrdinals == 0 && untrustworthyOrdinals == 0 &&
                positiveFiniteOrdinals + estimableZeroOrdinals + noEstimableWindowOrdinals == evaluatedOrdinals
    }

    /** Separate immutable status bytes; the linked score archive is not copied. */
    data class CompletedWindowStatusArchive(val identitySha256:String,val bytes:Long,
        val scoreArchiveIdentitySha256:String,val statusCommitSha256:String,val statusBytesSha256:String)

    @Throws(java.io.IOException::class)
    fun archiveCompletedWindowCounts(root:File,ordered:CompletedOrderEvidence,scoreArchive:CompletedOrderArchive,
        evidence:WindowCountEvidence,checkSpace:(Long)->Unit={},checkReadback:()->Unit=checkActive):CompletedWindowStatusArchive {
        require(count==grid&&windowJournal!=null&&ordered.evaluatedOrdinals==grid&&
            scoreArchive==archiveDescriptor(ordered))
        val descriptor=windowStatusArchiveDescriptor(ordered,evidence)
        val destination=windowStatusArchivePath(root,descriptor)
        val parent=checkNotNull(destination.parent)
        Files.createDirectories(parent)
        val partial=parent.resolve(destination.fileName.toString()+".part")
        fun verifyStored()=verifyCompletedWindowStatusArchive(root,key,grid,resolution,ordered,evidence,checkReadback)
        if(Files.exists(destination,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
            val checked=verifyStored();Files.deleteIfExists(partial);return checked
        }
        checkReadback()
        val commit=File(manifest.path+".window-commit-"+evidence.scoreManifestSha256)
        val status=File(manifest.path+".window-counts")
        copyExactArchiveParts(partial,commit,104,status,grid*12L,descriptor.bytes,checkSpace,checkReadback)
        WindowStatusJournal.verifyArchived(partial,archivePath(root,scoreArchive),key,grid,resolution,
            ordered,evidence,checkReadback)
        checkReadback()
        if(!Files.exists(destination,java.nio.file.LinkOption.NOFOLLOW_LINKS))
            Files.move(partial,destination,StandardCopyOption.ATOMIC_MOVE)
        val checked=verifyStored()
        Files.deleteIfExists(partial)
        return checked
    }

    private class WindowStatusJournal private constructor(
        private val manifest: File, private val scoreData: File, private val key: ByteArray,
        private val grid: Int, private val maxWindows: Int, private val file: java.nio.channels.FileChannel,
        private var entries: Int, private var chain: ByteArray, private var previous: File?,
        private val checkActive: () -> Unit,
    ) : AutoCloseable {
        private val buffer=ByteBuffer.allocate(256*12)
        private val md=MessageDigest.getInstance("SHA-256")
        private val word=ByteBuffer.allocate(24)
        private var staged: File?=null
        private val statusData get()=File(manifest.path+".window-counts")

        fun append(score:Double, finite:Int, nonrep:Int, flag:Int) {
            require(entries<grid && valid(finite,nonrep,flag,maxWindows))
            buffer.putInt(finite).putInt(nonrep).putInt(flag)
            chain=step(md,word,chain,entries,score.toRawBits(),finite,nonrep,flag)
            entries++
            if(!buffer.hasRemaining())flush()
        }

        private fun flush(){
            val n=buffer.position()
            if(n>0){
                buffer.flip()
                while(buffer.hasRemaining())if(file.write(buffer)<=0)
                    throw java.io.IOException("Window status write made no progress")
                buffer.clear()
            }
        }

        fun stage(scoreCommit:ByteArray,count:Int) {
            checkActive()
            require(entries==count)
            flush();file.force(true)
            val scoreHash=digest(scoreCommit)
            val payload=ByteBuffer.allocate(72).putInt(MAGIC)
                .put(scoreHash).putInt(count).put(chain).array()
            val contents=payload+digest(payload)
            val dest=commitPath(manifest,scoreHash)
            val tmp=Files.createTempFile(checkNotNull(dest.parentFile).toPath(),"window-commit-",".tmp").toFile()
            try {
                if(Files.exists(dest.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                    val existing=readExact(dest,104)
                    if(existing==null || !MessageDigest.isEqual(existing,contents)){
                        // A crash can leave a corrupt future object. It is
                        // replaceable only when the old authoritative score
                        // selector is provably different (or absent).
                        val selected=readScoreManifest(manifest)
                        val absent=!Files.exists(manifest.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        if(!absent&&(selected==null||MessageDigest.isEqual(digest(selected),scoreHash)))
                            throw java.io.IOException("Selected or uncertain window status commit must not be overwritten")
                        FileOutputStream(tmp).use{out->out.write(contents);out.fd.sync()}
                        Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING)
                    }
                }else{
                    FileOutputStream(tmp).use{out->out.write(contents);out.fd.sync()}
                    Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE)
                }
                staged=dest
            }finally{tmp.delete()}
        }

        fun acceptPublished() {
            val current=checkNotNull(staged)
            // The score manifest now selects current. A failed cleanup only
            // leaves an orphan, never changes which sidecar is authoritative.
            if(previous!=current)previous?.delete()
            previous=current;staged=null
        }

        fun evidence(count:Int,readback:()->Unit):WindowCountEvidence? {
            if(count!=grid||entries!=grid||buffer.position()!=0)return null
            val scoreCommit=readScoreManifest(manifest)?:return null
            if(statusData.length()!=12L*grid||scoreData.length()!=8L*grid)return null
            val sealed=readCommit(manifest,scoreCommit,count)?:return null
            val checked=try{replay(statusData,scoreData,key,grid,count,maxWindows,readback,exactEof=true)}
                catch(_:java.io.IOException){null}?:return null
            if(!MessageDigest.isEqual(checked.chain,sealed.second)||
                !MessageDigest.isEqual(checked.chain,chain))return null
            return checked.evidence(count,hex(digest(scoreCommit)),sealed.sha256)
        }

        override fun close()=file.close()

        companion object {
            private const val MAGIC=0x48574331 // HWC1
            private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
            private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
            private fun commitPath(manifest:File,scoreHash:ByteArray)=File(manifest.path+".window-commit-"+hex(scoreHash))
            private fun readExact(path:File,length:Int):ByteArray? {
                // Check type and enforce the fixed bound on the actual open
                // stream, not just a pre-read length. Do not follow symlinks.
                if(!Files.isRegularFile(path.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))return null
                return try {
                    DataInputStream(Files.newInputStream(path.toPath(),
                        java.nio.file.LinkOption.NOFOLLOW_LINKS)).use{input->
                        ByteArray(length).also{input.readFully(it)}.takeIf{input.read()==-1}
                    }
                }catch(_:java.io.IOException){null}
            }
            private fun readScoreManifest(manifest:File):ByteArray? =readExact(manifest,108)
            private fun initial(key:ByteArray,grid:Int)=digest(
                "HUNTER_BLS_WINDOW_COUNT_ORDER_V1\n".toByteArray(Charsets.UTF_8)+key+ByteBuffer.allocate(4).putInt(grid).array())
            private fun step(md:MessageDigest,word:ByteBuffer,previous:ByteArray,ordinal:Int,
                scoreBits:Long,finite:Int,nonrep:Int,flag:Int):ByteArray {
                word.clear();word.putInt(ordinal).putLong(scoreBits).putInt(finite).putInt(nonrep).putInt(flag)
                md.update(previous);return md.digest(word.array())
            }
            private fun valid(finite:Int,nonrep:Int,flag:Int,maxWindows:Int):Boolean =
                (finite==-1&&nonrep==-1&&flag==-1)||
                    (finite>=0&&nonrep>=0&&finite.toLong()+nonrep<=maxWindows&&flag in 0..1)
            private data class StatusCommit(val first:File,val second:ByteArray,val sha256:String)
            private fun readCommit(manifest:File,scoreCommit:ByteArray,count:Int):StatusCommit? {
                val scoreHash=digest(scoreCommit)
                val path=commitPath(manifest,scoreHash)
                val contents=readExact(path,104)?:return null
                val payload=contents.copyOf(72)
                if(!MessageDigest.isEqual(digest(payload),contents.copyOfRange(72,104)))return null
                val b=ByteBuffer.wrap(payload)
                val storedHash=ByteArray(32)
                if(b.int!=MAGIC)return null
                b.get(storedHash)
                if(!MessageDigest.isEqual(storedHash,scoreHash)||b.int!=count)return null
                return StatusCommit(path,ByteArray(32).also{b.get(it)},hex(digest(contents)))
            }
            private data class Replay(val chain:ByteArray,var positive:Int=0,var zero:Int=0,
                var noWindow:Int=0,var invalid:Int=0,var unknown:Int=0,
                val arithmeticInvalid:Int=0,val nonrepOrdinals:Int=0,val inconsistentPositive:Int=0,
                var finiteWindows:Long=0,val nonrepWindows:Long=0,
                val statusBytesSha256:String,val scoreBytesSha256:String) {
                fun evidence(count:Int,scoreManifestSha:String,statusCommitSha:String)=WindowCountEvidence(
                    count,hex(chain),scoreManifestSha,positive,zero,noWindow,invalid,unknown,
                    arithmeticInvalid,nonrepOrdinals,inconsistentPositive,finiteWindows,nonrepWindows,
                    statusBytesSha256,statusCommitSha)
            }
            private fun replay(status:File,scores:File,key:ByteArray,grid:Int,count:Int,maxWindows:Int,
                checkActive:()->Unit,exactEof:Boolean=false):Replay? {
                if(!Files.isRegularFile(status.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS)||
                    status.length()<12L*count||scores.length()<8L*count)return null
                DataInputStream(BufferedInputStream(Files.newInputStream(status.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))).use{a->
                    DataInputStream(BufferedInputStream(Files.newInputStream(scores.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))).use{b->
                        return replayWords(a,b,key,grid,count,maxWindows,checkActive,exactEof)
                    }
                }
            }

            // Both inputs are positioned at the first raw word, whether from
            // live checkpoint files or independently retained archives.
            private fun replayWords(a:DataInputStream,b:DataInputStream,key:ByteArray,grid:Int,count:Int,
                maxWindows:Int,checkActive:()->Unit,exactEof:Boolean):Replay? {
                var chain=initial(key,grid)
                val md=MessageDigest.getInstance("SHA-256")
                val word=ByteBuffer.allocate(24)
                val statusDigest=MessageDigest.getInstance("SHA-256")
                val scoreDigest=MessageDigest.getInstance("SHA-256")
                val statusWord=ByteBuffer.allocate(12)
                val scoreWord=ByteBuffer.allocate(8)
                var positive=0;var zero=0;var noWindow=0;var invalid=0;var unknown=0
                var arithmeticInvalid=0;var nonrepOrdinals=0;var inconsistentPositive=0
                var totalFinite=0L;var totalNonrep=0L
                repeat(count){ordinal->
                    if((ordinal and 1023)==0)checkActive()
                    val finite=a.readInt();val nonrep=a.readInt();val flag=a.readInt();val bits=b.readLong()
                    val score=Double.fromBits(bits)
                    if(!score.isFinite()||score<0||!valid(finite,nonrep,flag,maxWindows))return null
                    // Fixed big-endian Int/Long words are a byte-exact bijection.
                    statusWord.clear();statusWord.putInt(finite).putInt(nonrep).putInt(flag)
                    scoreWord.clear();scoreWord.putLong(bits)
                    statusDigest.update(statusWord.array());scoreDigest.update(scoreWord.array())
                    chain=step(md,word,chain,ordinal,bits,finite,nonrep,flag)
                    if(flag<0)unknown++ else {
                        totalFinite+=finite;totalNonrep+=nonrep
                        if(flag!=0)arithmeticInvalid++
                        if(nonrep>0)nonrepOrdinals++
                        if(score>0&&finite==0)inconsistentPositive++
                        when {
                            flag!=0||nonrep>0||score>0&&finite==0->invalid++
                            score>0->positive++
                            finite>0->zero++
                            else->noWindow++
                        }
                    }
                }
                if(exactEof&&(a.read()!=-1||b.read()!=-1))return null
                checkActive()
                return Replay(chain,positive,zero,noWindow,invalid,unknown,
                    arithmeticInvalid,nonrepOrdinals,inconsistentPositive,totalFinite,totalNonrep,
                    hex(statusDigest.digest()),hex(scoreDigest.digest()))
            }

            /** Validate both independent byte streams together without
             * materializing scores or status arrays. The score archive's
             * manifest and raw SHA must match the previously sealed proof;
             * the original HWC1 commit selects the exact count+chain. */
            fun verifyArchived(statusPath:java.nio.file.Path,scorePath:java.nio.file.Path,key:ByteArray,
                grid:Int,resolution:HunterBlsResolution,ordered:CompletedOrderEvidence,
                expected:WindowCountEvidence,checkReadback:()->Unit) {
                checkReadback()
                if(!Files.isRegularFile(statusPath,java.nio.file.LinkOption.NOFOLLOW_LINKS)||
                    !Files.isRegularFile(scorePath,java.nio.file.LinkOption.NOFOLLOW_LINKS)||
                    Files.size(statusPath)!=104L+12L*grid||Files.size(scorePath)!=108L+8L*grid)
                    throw java.io.IOException("Missing or invalid retained status/score archive length")
                DataInputStream(BufferedInputStream(Files.newInputStream(statusPath,java.nio.file.LinkOption.NOFOLLOW_LINKS))).use{a->
                    DataInputStream(BufferedInputStream(Files.newInputStream(scorePath,java.nio.file.LinkOption.NOFOLLOW_LINKS))).use{b->
                        val statusCommit=ByteArray(104).also(a::readFully)
                        val scoreCommit=ByteArray(108).also(b::readFully)
                        val scoreHash=digest(scoreCommit)
                        val statusPayload=statusCommit.copyOf(72)
                        val scorePayload=scoreCommit.copyOf(76)
                        if(hex(digest(statusCommit))!=expected.statusCommitSha256||
                            !MessageDigest.isEqual(digest(statusPayload),statusCommit.copyOfRange(72,104))||
                            hex(scoreHash)!=ordered.commitManifestSha256||
                            !MessageDigest.isEqual(digest(scorePayload),scoreCommit.copyOfRange(76,108)))
                            throw java.io.IOException("Retained status/score manifest digest")
                        val sh=ByteBuffer.wrap(scorePayload)
                        val storedKey=ByteArray(32).also{sh.get(it)}
                        if(!storedKey.contentEquals(key)||sh.int!=grid||sh.int!=grid||
                            sh.int!=ordered.firstMaximumOrdinal||sh.long!=ordered.rawMaximumSignalResidue.toRawBits())
                            throw java.io.IOException("Retained status linked score identity")
                        val wh=ByteBuffer.wrap(statusPayload)
                        if(wh.int!=MAGIC)throw java.io.IOException("Retained status commit magic")
                        val storedScoreHash=ByteArray(32).also{wh.get(it)}
                        if(!MessageDigest.isEqual(storedScoreHash,scoreHash)||wh.int!=grid)
                            throw java.io.IOException("Retained status commit score selector")
                        val storedChain=ByteArray(32).also{wh.get(it)}
                        val replay=replayWords(a,b,key,grid,grid,resolution.phaseBins*resolution.maxWidthBins,
                            checkReadback,true)?:throw java.io.IOException("Retained invalid status or score words")
                        val actual=replay.evidence(grid,hex(scoreHash),hex(digest(statusCommit)))
                        if(!MessageDigest.isEqual(replay.chain,storedChain)||actual!=expected||
                            replay.scoreBytesSha256!=ordered.spectrumBytesSha256)
                            throw java.io.IOException("Retained status chain/word/count mismatch")
                    }
                }
            }

            fun open(manifest:File,scores:File,key:ByteArray,grid:Int,count:Int,maxWindows:Int,
                checkActive:()->Unit):WindowStatusJournal? {
                val status=File(manifest.path+".window-counts")
                var chain=initial(key,grid)
                var previous:File?=null
                if(count>0){
                    // Legacy or corrupt status does not invalidate historical
                    // score arithmetic; it can never acquire estimability proof.
                    val scoreCommit=readScoreManifest(manifest)?:return null
                    val sealed=readCommit(manifest,scoreCommit,count)?:return null
                    val checked=try{replay(status,scores,key,grid,count,maxWindows,checkActive)}
                        catch(_:java.io.IOException){null}?:return null
                    if(!MessageDigest.isEqual(checked.chain,sealed.second))return null
                    chain=checked.chain;previous=sealed.first
                }
                val path=status.toPath()
                if(Files.exists(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)&&
                    !Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS))return null
                val file=java.nio.channels.FileChannel.open(path,java.nio.file.StandardOpenOption.READ,
                    java.nio.file.StandardOpenOption.WRITE,java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)
                try {
                    file.truncate(12L*count);file.position(12L*count)
                    return WindowStatusJournal(manifest,scores,key,grid,maxWindows,file,count,chain,previous,checkActive)
                }catch(e:Exception){file.close();throw e}
            }
        }
    }

    /** Opt in before actual search. Historical callers and V1 prefixes
     * retain original score behavior without a manufactured status prefix. */
    fun enableWindowCountJournal(checkReadback:()->Unit=checkActive) {
        check(windowJournal==null)
        windowJournal=WindowStatusJournal.open(manifest,data,key,grid,count,
            resolution.phaseBins*resolution.maxWidthBins,checkReadback)
    }

    /** Available only while the matching committed score/status checkpoint
     * exists. The existing score-only archive cannot restore this evidence. */
    fun completedWindowCountEvidence(checkReadback:()->Unit=checkActive):WindowCountEvidence?=
        windowJournal?.evidence(count,checkReadback)

    override fun close() {try{windowJournal?.close()}finally{scores.close()}}

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
}
