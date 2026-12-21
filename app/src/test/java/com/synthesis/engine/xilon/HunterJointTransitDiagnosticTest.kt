package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterJointTransitDiagnosticTest {
    private val a = HunterJointTransitDiagnostic.FixedTransit(.81,.25,.10)
    private val b = HunterJointTransitDiagnostic.FixedTransit(1.62,.26,.08)
    private val dt = 120.0 / 86400.0

    @Test fun streamingJointFitPreservesAnOverlappingTermWithoutCallingItDetected() {
        val samples = (0..10000).asSequence().map { i ->
            val t = (i - 500) * dt
            HunterJointTransitDiagnostic.Sample(t, .003 - .02*a.exposureProfile(t,dt) -
                75e-6*b.exposureProfile(t,dt), 1.0 + i % 4)
        }
        val fit = requireNotNull(HunterJointTransitDiagnostic.fit(samples,a,b,dt,false))
        assertEquals(.02, fit.primaryDepth!!, 1e-12)
        assertEquals(75e-6, fit.secondaryDepth, 1e-12)
        assertEquals(.003, fit.intercept, 1e-12)
        assertTrue(fit.overlapRows > 0)
        val mask = HunterJointTransitDiagnostic.fit(samples,a,b,dt,true)
        assertTrue(mask == null || mask.secondaryInformation < fit.secondaryInformation)
    }

    @Test fun identicalTemplatesAreUnidentifiableNotAZeroDepth() {
        val samples = (0..1000).asSequence().map {
            val t = it * dt
            HunterJointTransitDiagnostic.Sample(t, -.02*a.exposureProfile(t,dt), 1.0)
        }
        assertNull(HunterJointTransitDiagnostic.fit(samples,a,a,dt,false))
    }

    @Test fun exposureIntegrationDiffersFromAnInstantaneousSampleAtIngress() {
        val t = a.epoch + a.durationDays / 2
        val integrated = a.exposureProfile(t,dt)
        assertTrue(integrated in 1e-6..0.1)
        assertTrue(a.intersects(t,dt))
    }
    @Test fun exactIngressIntegrationRetainsTheContactSliverBetweenMidpoints() {
        val transit = HunterJointTransitDiagnostic.FixedTransit(.25,0.0,.01)
        val width = .006
        val sliver = 1e-5
        val t = .005 + width/2 - sliver
        val expected = sliver*sliver / (2 * (.15 * .01) * width)
        assertEquals(expected, transit.exposureProfile(t,width), 1e-15)
        assertEquals(expected, transit.exposureProfile(-t,width), 1e-15)
        assertEquals(expected, transit.exposureProfile(t+.25,width), 1e-15)
        assertEquals(0.0, transit.exposureProfile(t+sliver*2,width), 0.0)
        // The entire transit fits inside this window: total trapezoid area.
        assertEquals((.01-.15*.01)/.02, transit.exposureProfile(0.0,.02), 1e-15)
    }

    @Test fun duplicateCadenceInMaskedWindowDoesNotSilentlyPass() {
        val row = HunterJointTransitDiagnostic.Sample(a.epoch, 0.0, 1.0)
        assertThrows(IllegalArgumentException::class.java) {
            HunterJointTransitDiagnostic.fit(sequenceOf(row,row),a,b,dt,true)
        }
    }

    @Test fun checkedCancellationStopsStreamingWork() {
        var consumed = 0
        val rows = (0..10000).asSequence().map {
            consumed++
            HunterJointTransitDiagnostic.Sample(it*dt, 0.0, 1.0)
        }
        var checks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            HunterJointTransitDiagnostic.fit(rows,a,b,dt,false) {
                if (++checks > 1) throw java.util.concurrent.CancellationException()
            }
        }
        assertEquals(256, consumed)
    }

}
