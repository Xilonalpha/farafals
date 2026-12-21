package com.synthesis.data.repository.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/** Rebuildable derived file. Published only after validation of the whole pinned source. */
internal class NasaArchiveSeekIndex(private val source: File, private val gson: Gson) {
    private val cache = File(source.parentFile, "${source.name}.browse-index")
    private val locks = stripes[(cache.absolutePath.hashCode() and Int.MAX_VALUE) % stripes.size]
    private data class Header(val stamp: String, val summary: NasaArchiveDiskSnapshot.BrowsePage)

    private fun stamp(checkActive: () -> Unit): String {
        checkActive()
        val path = source.toPath()
        val basic = Files.readAttributes(path, BasicFileAttributes::class.java)
        // Linux/Android change time (which also changes on in-place rewrites that
        // restore mtime) plus inode. If not exposed, hash the full source instead.
        val unix = try { Files.readAttributes(path, "unix:dev,ino,ctime,size,lastModifiedTime") }
            catch (_: UnsupportedOperationException) { null }
            catch (_: IllegalArgumentException) { null }
        val fields = listOf("dev","ino","ctime","size","lastModifiedTime")
        if (unix != null && fields.all { unix[it] != null }) return fields.joinToString("|") { unix[it].toString() }
        val digest = MessageDigest.getInstance("SHA-256")
        source.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        check(Files.readAttributes(path,BasicFileAttributes::class.java).let {
            it.size()==basic.size() && it.fileKey()==basic.fileKey() && it.lastModifiedTime()==basic.lastModifiedTime()
        }) { "Snapshot changed during hashing" }
        return "sha256|${basic.size()}|" + digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun <T> readPinned(checkActive: () -> Unit, read: () -> T): T? {
        val pinned=stamp(checkActive)
        val result=read()
        return result.takeIf { pinned == stamp(checkActive) }
    }

    private fun checksum(bytes: ByteArray, ordinal: Long? = null): ByteArray =
        MessageDigest.getInstance("SHA-256").let {
            if (ordinal != null) it.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(ordinal).array())
            it.digest(bytes)
        }

    fun page(generation: Long, offset: Long, size: Int, checkActive: () -> Unit,
        build: ((ExoplanetCandidate) -> Unit) -> NasaArchiveDiskSnapshot.BrowsePage
    ): NasaArchiveDiskSnapshot.BrowsePage? {
        while (!locks.tryLock(50, TimeUnit.MILLISECONDS)) checkActive()
        try {
            val identity = stamp(checkActive)
            val existing = try {
                if (cache.isFile) read(generation,offset,size,identity,checkActive) else null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
            if (existing != null) return existing.takeIf { identity == stamp(checkActive) }
            val working = File.createTempFile("nasa-browse-", ".pending", source.parentFile)
            try {
                val seek = File.createTempFile("nasa-seek-", ".pending", source.parentFile)
                try {
                    RandomAccessFile(working, "rw").use { out ->
                        out.writeLong(MAGIC)
                        out.writeLong(0)
                        out.writeLong(0)
                        RandomAccessFile(seek,"rw").use { entries ->
                            var ordinal=0L
                            val summary=build { row ->
                                checkActive()
                                val bytes=gson.toJson(row).toByteArray(Charsets.UTF_8)
                                require(bytes.size in 1..MAX_RECORD_BYTES)
                                entries.writeLong(out.filePointer)
                                entries.writeInt(bytes.size)
                                entries.write(checksum(bytes,ordinal++))
                                out.write(bytes)
                            }
                            check(summary.totalRows == ordinal && summary.matchingRows == ordinal &&
                                summary.retrievedMillis == generation && summary.rows.isEmpty())
                            val indexStart=out.filePointer
                            seek.inputStream().use { input ->
                                val buffer=ByteArray(64*1024)
                                while (true) {
                                    checkActive()
                                    val n=input.read(buffer)
                                    if (n < 0) break
                                    out.write(buffer,0,n)
                                }
                            }
                            val footer=out.filePointer
                            val bytes=gson.toJson(Header(identity,summary)).toByteArray(Charsets.UTF_8)
                            check(bytes.size in 1..MAX_HEADER_BYTES)
                            out.write(bytes); out.write(checksum(bytes))
                            out.seek(8); out.writeLong(indexStart); out.writeLong(footer)
                            out.fd.sync()
                        }
                    }
                    check(identity == stamp(checkActive))
                    Files.move(working.toPath(),cache.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                } finally { seek.delete() }
            } finally { working.delete() }
            return read(generation,offset,size,identity,checkActive)?.takeIf { identity == stamp(checkActive) }
        } finally { locks.unlock() }
    }

    private fun read(generation:Long, offset:Long, size:Int, identity:String, checkActive:()->Unit)
        :NasaArchiveDiskSnapshot.BrowsePage? = RandomAccessFile(cache,"r").use { input ->
        check(input.readLong()==MAGIC)
        val indexStart=input.readLong()
        val footer=input.readLong()
        check(indexStart >= 24 && footer >= indexStart)
        val headerSize=input.length()-footer-32
        check(headerSize in 1L..MAX_HEADER_BYTES.toLong())
        input.seek(footer)
        val raw=ByteArray(headerSize.toInt()).also(input::readFully)
        check(MessageDigest.isEqual(checksum(raw),ByteArray(32).also(input::readFully)))
        val (stored,summary)=gson.fromJson(raw.toString(Charsets.UTF_8),Header::class.java)
        if (stored != identity || summary.retrievedMillis != generation) return null
        val rows=summary.totalRows
        check(rows > 0 && rows==summary.matchingRows && (footer-indexStart)/ENTRY == rows && (footer-indexStart)%ENTRY==0L)
        require(offset <= rows)
        val items=ArrayList<ExoplanetCandidate>(size)
        for (ordinal in offset until offset+minOf(rows-offset,size.toLong())) {
            checkActive()
            input.seek(indexStart+ordinal*ENTRY)
            val position=input.readLong()
            val length=input.readInt()
            val expected=ByteArray(32).also(input::readFully)
            check(length in 1..MAX_RECORD_BYTES && position in 24..indexStart-length)
            input.seek(position)
            val row=ByteArray(length).also(input::readFully)
            check(MessageDigest.isEqual(expected,checksum(row,ordinal)))
            items += gson.fromJson(row.toString(Charsets.UTF_8),ExoplanetCandidate::class.java).copy(isLocalSnapshot=true)
        }
        summary.copy(rows=items,offset=offset)
    }

    companion object {
        private const val MAGIC=0x4e41534153454531L
        private const val ENTRY=44L
        private const val MAX_HEADER_BYTES=16*1024
        private const val MAX_RECORD_BYTES=16*1024*1024
        private val stripes=Array(32){ ReentrantLock() }
    }
}
