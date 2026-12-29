package com.synthesis.engine.roman

import java.io.File
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

internal data class RomanCgiCacheResult(
    val image: RomanCgiImagePreview, val retrievedUtc: Instant, val locality: String
)

/** One bounded exact-product cache. Corrupt or incomplete copies are never shown as evidence. */
internal object RomanCgiVerifiedCache {
    private const val PREFIX = Long.SIZE_BYTES + 32
    private fun receiptDigest(product:String,size:Int,utc:Instant,image:RomanCgiImagePreview):ByteArray {
        val header = ByteArrayOutputStream()
        DataOutputStream(header).use {
            it.writeUTF("SINTESYS-ROMAN-CGI-V2")
            it.writeUTF(product); it.writeInt(size); it.writeLong(utc.toEpochMilli())
            it.writeUTF(image.sha256)
        }
        return MessageDigest.getInstance("SHA-256").digest(header.toByteArray())
    }
    private fun verifyReceipt(expected:ByteArray,product:String,size:Int,utc:Instant,image:RomanCgiImagePreview) {
        require(MessageDigest.isEqual(expected,receiptDigest(product,size,utc,image))) {
            "Roman CGI cache receipt changed"
        }
    }

    @Synchronized
    fun loadFile(directory: File, product: String, size: Int, download: (java.io.OutputStream) -> Unit,
        verify: (RomanFitsSource) -> RomanCgiImagePreview, now: () -> Instant
    ): RomanCgiCacheResult {
        require(product.matches(Regex("[a-zA-Z0-9._-]+")) && size in 1..RomanCgiFitsPreview.maxBytes)
        val target=File(directory,"roman-verified-v2-$product")
        val prefix=PREFIX
        val cached=try {
            if (target.length()!=prefix.toLong()+size) null else {
                val (utc,digest)=java.io.DataInputStream(target.inputStream()).use {
                    Instant.ofEpochMilli(it.readLong()) to ByteArray(32).also(it::readFully)
                }
                require(utc > Instant.EPOCH && utc <= now())
                val image=verify(RomanFitsSource.file(target,prefix))
                verifyReceipt(digest,product,size,utc,image)
                RomanCgiCacheResult(image,utc,"CACHE")
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
        if (cached!=null) return cached
        val partial=File.createTempFile("roman-cgi-", ".partial", directory)
        try {
            java.io.FileOutputStream(partial).use { raw ->
                val out=java.io.DataOutputStream(raw.buffered(32*1024))
                out.write(ByteArray(PREFIX))
                download(out)
                out.flush()
                raw.fd.sync()
            }
            require(partial.length()==prefix.toLong()+size)
            val image=verify(RomanFitsSource.file(partial,prefix))
            val utc=now()
            require(utc > Instant.EPOCH)
            java.io.RandomAccessFile(partial,"rw").use { raw ->
                raw.writeLong(utc.toEpochMilli())
                raw.write(receiptDigest(product,size,utc,image))
                raw.fd.sync()
            }
            try {
                Files.move(partial.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            } catch (_: IOException) { /* verified result can still be displayed */ }
            return RomanCgiCacheResult(image,Instant.ofEpochMilli(utc.toEpochMilli()),"LIVE")
        } finally { partial.delete() }
    }

    @Synchronized
    fun load(
        directory: File, product: String, size: Int, download: () -> ByteArray,
        verify: (ByteArray) -> RomanCgiImagePreview, now: () -> Instant
    ): RomanCgiCacheResult {
        require(product.matches(Regex("[a-zA-Z0-9._-]+")) && size in 1..RomanCgiFitsPreview.maxBytes)
        val target = File(directory, "roman-verified-v2-$product")
        val prefixLength = PREFIX
        val cached = try {
            if (target.length() != prefixLength.toLong() + size) null else {
                java.io.DataInputStream(target.inputStream().buffered()).use { input ->
                    val utc = Instant.ofEpochMilli(input.readLong())
                    require(utc > Instant.EPOCH && utc <= now())
                    val expected = ByteArray(32).also(input::readFully)
                    val bytes = ByteArray(size)
                    input.readFully(bytes)
                    require(input.read() == -1)
                    val image=verify(bytes)
                    verifyReceipt(expected,product,size,utc,image)
                    RomanCgiCacheResult(image, utc, "CACHE")
                }
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
        if (cached != null) return cached

        val bytes = download()
        require(bytes.size == size)
        val image = verify(bytes)
        val utc = now()
        require(utc > Instant.EPOCH)
        try {
            val partial = File.createTempFile("roman-cgi-", ".partial", directory)
            try {
                java.io.FileOutputStream(partial).use { raw ->
                    val output=DataOutputStream(raw.buffered())
                    output.writeLong(utc.toEpochMilli())
                    output.write(receiptDigest(product,size,utc,image))
                    output.write(bytes)
                    output.flush(); raw.fd.sync()
                }
                Files.move(partial.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
            } finally { partial.delete() }
        } catch (_: IOException) {
            // Disk full or unsupported atomic write: preserve the verified live result only.
        }
        return RomanCgiCacheResult(image, Instant.ofEpochMilli(utc.toEpochMilli()), "LIVE")
    }
}
