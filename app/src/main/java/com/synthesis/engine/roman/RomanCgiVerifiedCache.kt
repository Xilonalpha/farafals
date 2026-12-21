package com.synthesis.engine.roman

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

internal data class RomanCgiCacheResult(
    val image: RomanCgiImagePreview, val retrievedUtc: Instant, val locality: String
)

/** One bounded exact-product cache. Corrupt or incomplete copies are never shown as evidence. */
internal object RomanCgiVerifiedCache {
    @Synchronized
    fun load(
        directory: File, product: String, size: Int, download: () -> ByteArray,
        verify: (ByteArray) -> RomanCgiImagePreview, now: () -> Instant
    ): RomanCgiCacheResult {
        require(product.matches(Regex("[a-zA-Z0-9._-]+")) && size in 1..RomanCgiFitsPreview.maxBytes)
        val target = File(directory, "roman-verified-$product")
        val prefixLength = Long.SIZE_BYTES
        val cached = try {
            if (target.length() != prefixLength.toLong() + size) null else {
                java.io.DataInputStream(target.inputStream().buffered()).use { input ->
                    val utc = Instant.ofEpochMilli(input.readLong())
                    require(utc > Instant.EPOCH && utc <= now())
                    val bytes = ByteArray(size)
                    input.readFully(bytes)
                    require(input.read() == -1)
                    RomanCgiCacheResult(verify(bytes), utc, "CACHE")
                }
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
        if (cached != null) return cached

        val bytes = download()
        require(bytes.size == size)
        val image = verify(bytes)
        val utc = now()
        try {
            val partial = File.createTempFile("roman-cgi-", ".partial", directory)
            try {
                java.io.DataOutputStream(partial.outputStream().buffered()).use { output ->
                    output.writeLong(utc.toEpochMilli())
                    output.write(bytes)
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
