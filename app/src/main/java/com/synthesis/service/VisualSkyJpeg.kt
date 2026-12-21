package com.synthesis.service

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Visual preview budget, not the size limit of CDS's scientific FITS service. */
internal object VisualSkyJpeg {
    const val MIN_DIMENSION = 32
    const val MAX_DIMENSION = 2048
    const val MAX_BYTES = 8 * 1024 * 1024

    fun readPayload(input: InputStream, declaredLength: Long, checkActive: () -> Unit = {}): ByteArray {
        if (declaredLength == 0L || declaredLength > MAX_BYTES)
            throw IOException("CDS visual JPEG size is outside the preview budget.")
        val output = ByteArrayOutputStream(8192)
        val buffer = ByteArray(8192)
        var count = 0
        while (true) {
            checkActive()
            // Read at most one byte past the budget to detect lengthless overflows.
            val size = input.read(buffer, 0, minOf(buffer.size, MAX_BYTES - count + 1))
            if (size < 0) break
            if (size == 0 || size > MAX_BYTES - count)
                throw IOException("CDS visual JPEG exceeded the preview budget.")
            output.write(buffer, 0, size)
            count += size
        }
        if (declaredLength >= 0L && count.toLong() != declaredLength)
            throw IOException("Incomplete CDS visual JPEG response.")
        val data = output.toByteArray()
        if (data.size < 3 || data[0] != 0xff.toByte() || data[1] != 0xd8.toByte() ||
            data[2] != 0xff.toByte()) throw IOException("CDS response is not a JPEG preview.")
        return data
    }

    fun matchesBounds(requested: Int, width: Int, height: Int, mime: String?): Boolean =
        requested in MIN_DIMENSION..MAX_DIMENSION && width == requested && height == requested &&
            mime.equals("image/jpeg", ignoreCase = true)
}
