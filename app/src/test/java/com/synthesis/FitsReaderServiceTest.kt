package com.synthesis

import com.synthesis.service.FitsImageParser
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FitsReaderServiceTest {

    private val parser = FitsImageParser()

    private fun buildHeader(cards: List<String>): ByteArray {
        val sb = StringBuilder()
        for (card in cards) {
            sb.append(card.padEnd(80, ' ').take(80))
        }
        sb.append("END".padEnd(80, ' '))
        while (sb.length % 2880 != 0) {
            sb.append(' ')
        }
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }

    @Test
    fun testFits16BitSignedWithBzeroAndAperturePhotometry() {
        val width = 16
        val height = 16

        val headerBytes = buildHeader(
            listOf(
                "SIMPLE  =                    T / Standard FITS format",
                "BITPIX  =                   16 / 16-bit signed integer",
                "NAXIS   =                    2 / 2D image matrix",
                "NAXIS1  =                   16 / Width in pixels",
                "NAXIS2  =                   16 / Height in pixels",
                "BSCALE  =                  1.0 / Linear scale factor",
                "BZERO   =              32768.0 / Offset for unsigned integers",
                "BUNIT   = 'ADU' / Detector counts",
                "GAIN    =                  1.5 / Electrons per ADU",
                "RDNOISE =                  4.2 / Readout noise in electrons",
                "OBJECT  = 'Kepler-186 f'       / Astronomical target",
                "TELESCOP= 'Kepler Space Tel'   / Observatory",
                "EXPTIME =               1765.4 / Exposure time in seconds"
            )
        )

        val dataBuffer = ByteBuffer.allocate(2880).order(ByteOrder.BIG_ENDIAN)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val physicalVal = if (x == 8 && y == 8) 15000 else 500
                val rawShort = (physicalVal - 32768).toShort()
                dataBuffer.putShort(rawShort)
            }
        }
        val fullFitsBytes = headerBytes + dataBuffer.array()
        assertEquals(5760, fullFitsBytes.size)

        val imageData = parser.parseFitsImage(fullFitsBytes, applySnrFilter = false)
        val meta = imageData.metadata
        assertEquals(16, meta.bitPix)
        assertEquals(2, meta.nAxis)
        assertEquals(16, meta.width)
        assertEquals(16, meta.height)
        assertEquals("Kepler-186 f", meta.targetObject)
        assertEquals("Kepler Space Tel", meta.telescope)
        assertEquals(1765.4, meta.expTimeSeconds, 0.01)
        assertEquals(1.5, meta.gainElectronsPerAdu, 0.01)
        assertEquals(4.2, meta.readNoiseElectrons, 0.01)

        // Verify FITS 4.0 linear scaling: physical = BZERO + BSCALE * raw
        assertEquals(15000f, imageData.getPixel(8, 8), 1.0f)
        assertEquals(500f, imageData.getPixel(0, 0), 1.0f)

        val ap = parser.computeAperturePhotometry(
            imageData = imageData,
            targetX = 8f,
            targetY = 8f,
            apRadius = 2f,
            skyInRadius = 4f,
            skyOutRadius = 6f
        )
        assertTrue("Net source flux should be strongly positive (got ${ap.netSourceFlux})", ap.netSourceFlux > 10000.0)
        assertEquals(500.0, ap.skyBackgroundPerPix, 1.0)
        assertTrue("Howell CCD SNR should be high for bright star (got ${ap.signalToNoiseRatio})", ap.signalToNoiseRatio > 50.0)
    }

    @Test
    fun testFitsFloat32Parsing() {
        val width = 8
        val height = 8
        val headerBytes = buildHeader(
            listOf(
                "SIMPLE  =                    T / Standard FITS format",
                "BITPIX  =                  -32 / 32-bit IEEE float",
                "NAXIS   =                    2 / 2D image matrix",
                "NAXIS1  =                    8 / Width",
                "NAXIS2  =                    8 / Height",
                "OBJECT  = 'TIC 150428135'      / TOI-700"
            )
        )

        val dataBuffer = ByteBuffer.allocate(2880).order(ByteOrder.BIG_ENDIAN)
        for (i in 0 until width * height) {
            dataBuffer.putFloat(if (i == 27) 1234.5f else 12.25f)
        }

        val imageData = parser.parseFitsImage(headerBytes + dataBuffer.array())
        assertEquals(-32, imageData.metadata.bitPix)
        assertEquals(1234.5f, imageData.pixels[27], 1e-3f)
        assertEquals(12.25f, imageData.pixels[0], 1e-3f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testInvalidZeroDimensionFitsThrows() {
        val headerBytes = buildHeader(
            listOf(
                "SIMPLE  =                    T",
                "BITPIX  =                    8",
                "NAXIS   =                    0"
            )
        )
        parser.parseFitsImage(headerBytes)
    }
}
