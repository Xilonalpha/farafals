package com.synthesis.service

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class VisualSkyJpegTest {
    private val marker = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe0.toByte())

    @Test fun onlyJpegMarkerAndConsistentLengthPassTransport() {
        assertArrayEquals(marker, VisualSkyJpeg.readPayload(ByteArrayInputStream(marker), -1))
        assertThrows(IOException::class.java) {
            VisualSkyJpeg.readPayload(ByteArrayInputStream(marker), marker.size.toLong() + 1)
        }
        assertThrows(IOException::class.java) {
            VisualSkyJpeg.readPayload(ByteArrayInputStream("SIMPLE  = T".encodeToByteArray()), -1)
        }
    }

    @Test fun declaredOversizeAvoidsReadAndChunkedOversizeReadsOnlyOneExtraByte() {
        var count = 0
        val stream = object : InputStream() {
            override fun read(): Int { count++; return 0 }
            override fun read(b: ByteArray, off: Int, len: Int): Int { count += len; return len }
        }
        assertThrows(IOException::class.java) {
            VisualSkyJpeg.readPayload(stream, VisualSkyJpeg.MAX_BYTES.toLong() + 1)
        }
        assertEquals(0, count)
        assertThrows(IOException::class.java) { VisualSkyJpeg.readPayload(stream, -1) }
        assertEquals(VisualSkyJpeg.MAX_BYTES + 1, count)
    }

    @Test fun onlyRequestedJpegBoundsProceedToPixelDecode() {
        assertTrue(VisualSkyJpeg.matchesBounds(420, 420, 420, "image/jpeg"))
        assertFalse(VisualSkyJpeg.matchesBounds(420, 420, 421, "image/jpeg"))
        assertFalse(VisualSkyJpeg.matchesBounds(420, 65535, 65535, "image/jpeg"))
        assertFalse(VisualSkyJpeg.matchesBounds(420, 420, 420, "image/png"))
        assertThrows(CancellationException::class.java) {
            VisualSkyJpeg.readPayload(ByteArrayInputStream(marker), -1) { throw CancellationException() }
        }
    }
}
