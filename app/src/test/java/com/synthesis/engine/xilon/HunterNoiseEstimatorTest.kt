package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HunterNoiseEstimatorTest {
    private val t=doubleArrayOf(0.0,0.002,0.007,0.012,0.041,0.055,0.06,0.12)
    private val f=doubleArrayOf(1.0,1.001,1.0011,1.0008,.9998,.9997,.9999,1.0002)
    private val e=doubleArrayOf(.0003,.0002,.0002,.0004,.0002,.0003,.0002,.0003)
    @Test fun profileMatchesCelerite2ReferenceWithJitter() {
        val p=t.indices.map{HunterNoiseEstimator.Point(t[it],f[it],e[it])}
        val ll=HunterNoiseEstimator.profileLogLikelihood(p,HunterCorrelatedTransitDiagnostic.Noise(.0004,.02,.0001))
        assertNotNull(ll)
        // Calculated with original celerite2 0.3.2 RealTerm and GLS intercept/slope.
        assertEquals(49.45528811033624,ll!!,1e-10)
    }
    @Test fun deterministicFiniteFitIncludesOptimizedWhiteComparator() {
        val p=(0..60).map{HunterNoiseEstimator.Point(it*.002+it%2*.0003,1+.001*sin(it*.12),.0001)}
        val n=checkNotNull(HunterNoiseEstimator.fit(p))
        assertEquals(n,HunterNoiseEstimator.fit(p))
        assertTrue(n.logLikelihood>=n.whiteLogLikelihood)
        assertTrue(n.noise.amplitude in 0.0..n.amplitudeUpper)
        assertTrue(n.noise.correlationDays in n.tauLowerDays..n.tauUpperDays)
    }
    @Test fun discoveryPrimaryMaskAndInvalidError() {
        val rows=(0..120).map{val x=it*.01;RawFitsCadence(x,1.0,1+.0003*cos(it*.091),.0001)}
        val fit=checkNotNull(HunterNoiseEstimator.estimate(rows,.3,.04,.05,.01))
        assertEquals(fit.logLikelihood,
            HunterNoiseEstimator.evaluate(rows,.3,.04,.05,.01,fit.noise)!!,1e-10)
        val changed=rows.map{it.copy(detrendedFlux=it.detrendedFlux+.0004*sin(it.btjd*13))}
        assertNotEquals(fit.logLikelihood,HunterNoiseEstimator.evaluate(changed,.3,.04,.05,.01,fit.noise))
        assertEquals(rows.count{abs(Math.IEEEremainder(it.btjd-.04,.3)) > (.05+.01)/2},fit.rows)
        assertNull(HunterNoiseEstimator.estimate(rows.toMutableList().apply{set(0,rows[0].copy(fluxError=null))},.3,.04,.05,.01))
        assertNull(HunterNoiseEstimator.fit(listOf(HunterNoiseEstimator.Point(1.0,1.0,0.0))))
    }
    @Test fun cancelledFitPropagates() {
        val p=t.indices.map{HunterNoiseEstimator.Point(t[it],f[it],e[it])}
        try{HunterNoiseEstimator.fit(p){throw java.util.concurrent.CancellationException("test")};fail()}
        catch(_:java.util.concurrent.CancellationException){}
    }
}
