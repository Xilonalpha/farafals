package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class AstropyBackendTest {
    @Test fun packagedLibraryReproducesUpstreamLikelihood() {
        // Numerical fixture only. Expected values from Astropy 8.0.3 fast likelihood.
        val points = List(1024) { i ->
            val y = if (i%128 in 28..35) -.01 else 0.0
            RawFitsCadence(i/128.0,1.0+y,y,.001)
        }
        val fit = AstropyBls.evaluate(points,listOf(1.0)).single()
        assertEquals(.24453125,fit.epoch,1e-10)
        assertEquals(.05859375,fit.durationDays,1e-10)
        assertEquals(.01,fit.depth,1e-10)
        assertEquals(3200.0,fit.likelihood,1e-7)
        assertEquals(77.45966692,fit.snr,1e-7)
        assertTrue(AstropyBls.evaluate(points.map { it.copy(fluxError=null) },listOf(1.0)).isEmpty())
    }
}
