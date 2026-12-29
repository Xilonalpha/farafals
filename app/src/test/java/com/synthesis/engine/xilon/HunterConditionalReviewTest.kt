package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
class HunterConditionalReviewTest {
    @Test fun physicalConditionalFitUsesAProvidedTimingWithoutRetiming() {
        val shapes=HunterConditionalReview.shapes(1.0,0.0,2.4,.001)
        assertEquals(3,shapes.size)
        val profile=shapes.first().model
        val exp=120.0/86400
        val rows=(0 until 5000).map { i ->
            val t=20+i*exp
            RawFitsCadence(t,1.0,-.001*profile.exposureProfile(t,exp),.0001)
        }
        val fit=HunterConditionalReview.fit(rows,shapes,HunterCorrelatedTransitDiagnostic.Noise(0.0,.03),exp,.5)
        assertEquals(3,fit.size)
        assertEquals(.001,fit.first().primarySecondary!!.primaryDepth,1e-10)
        assertEquals(0.0,fit.first().primarySecondary!!.secondaryDepth,1e-10)
        // The review returns all assumptions rather than choosing a geometry
        // or epoch from held-out flux. None is a measured impact parameter.
        assertEquals(shapes.map{it.name},fit.map{it.shape})
        assertTrue(HunterConditionalReview.fit(rows+rows.last(),shapes,
            HunterCorrelatedTransitDiagnostic.Noise(0.0,.03),exp,.5).isEmpty())
    }
}
