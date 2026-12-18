package com.synthesis

import com.synthesis.engine.xilon.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class PixelShape108Test {
    @Test fun centroidUsesOneBasedCoordinates() {
        val images = (9..12).map { v ->
            DoubleArray(121) { if (it in 59..61) v.toDouble() else 0.0 }
        }
        assertEquals(0.0, requireNotNull(TessPixelAudit.offset(images,6.0,6.0)),1e-10)
        assertEquals(2.0, requireNotNull(TessPixelAudit.offset(images,4.0,6.0)),1e-10)
        assertNull(TessPixelAudit.offset(images.take(2),6.0,6.0))
        assertNull(TessPixelAudit.offset(List(5){DoubleArray(121)},6.0,6.0))
    }

    @Test fun foldedDoubleWaveAndBox() {
        for (k in 0..2) {
            val rows = (0 until 1200).map { i ->
                val t = i/100.0
                val flux = if (k == 0) {
                    if (abs(t-round(t)) < 0.045) -0.01 else 0.0
                } else -0.01*cos(2*PI*k*t)
                RawFitsCadence(t,1.0+flux,flux,0.001)
            }
            val result = requireNotNull(compareTransitShape(rows,1.0,0.0,2.16,0.01))
            if (k == 0) {
                assertFalse(result.waveAlert)
                assertEquals(1.0,result.boxR2,1e-10)
            } else {
                assertTrue(result.waveAlert)
                assertEquals(k,result.harmonic)
                assertEquals(1.0,result.waveR2,1e-10)
            }
        }
    }
}
