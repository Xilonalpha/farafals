package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HunterCrossTrendReviewTest {
    @Test fun alternateTrendDoesNotDropCadencesOrDistortDegreeTwoTrend() {
        val n=2000
        val time=DoubleArray(n){it*120.0/86400}
        val flux=DoubleArray(n){1.0+.00000001*(it-1000.0)*(it-1000.0)}
        val err=DoubleArray(n){.001}
        val result=requireNotNull(HunterReferenceTrend.flatten(time,flux,err))
        assertEquals(n,result.size)
        for(i in 0 until n){
            assertEquals(time[i],result[i].btjd,0.0)
            assertEquals(flux[i],result[i].rawFlux,0.0)
            assertEquals(0.0,result[i].detrendedFlux,2e-10)
            assertEquals(err[i]/flux[i],result[i].fluxError!!,2e-12)
        }
        assertNull(HunterReferenceTrend.flatten(time.copyOf().apply{this[4]=this[3]},flux,err))
        assertNull(HunterReferenceTrend.flatten(time,flux,err.copyOf().apply{this[0]=Double.NaN}))
        // Trend-fit clipping must not remove a finite measured sample.
        val spike=flux.copyOf().apply{this[1000]=2.0}
        val retained=requireNotNull(HunterReferenceTrend.flatten(time,spike,err))
        assertEquals(n,retained.size)
        assertTrue(retained[1000].detrendedFlux>.25)
    }

    @Test fun originalMorphologyAndControlVetoCannotBeErasedByAlternateTrend() {
        val controls=listOf(PhaseControl(25,3,0),PhaseControl(50,3,0),PhaseControl(75,3,0))
        val partial=SectorCheck(status="PARTIAL",covered=4,supported=3,controls=controls)
        val repeated=partial.copy(status="REPEATED",supported=4)
        val baseline=HunterCrossTrendReview.Vote(true,true,partial)
        val alternative=HunterCrossTrendReview.Vote(true,true,repeated)
        assertTrue(HunterCrossTrendReview.corroborated(baseline,alternative))
        assertFalse(HunterCrossTrendReview.corroborated(baseline.copy(aMorphology=false),alternative))
        assertFalse(HunterCrossTrendReview.corroborated(baseline.copy(bMorphology=false),alternative))
        assertFalse(HunterCrossTrendReview.corroborated(baseline.copy(holdout=partial.copy(control=1)),alternative))
        assertFalse(HunterCrossTrendReview.corroborated(baseline.copy(holdout=partial.copy(controls=emptyList())),alternative))
        assertFalse(HunterCrossTrendReview.corroborated(baseline,alternative.copy(bMorphology=false)))
        assertFalse(HunterCrossTrendReview.corroborated(baseline,alternative.copy(holdout=partial)))
    }

    @Test fun secondaryPhaseIsNominatedInAAndNeverRetimedToB() {
        fun rows(start:Int,offset:Double)= (0 until 3000).map { i ->
            val t=start+i*.003
            val p=t-floor(t)
            val secondary=if(abs(p-offset)<.025) -.025 else 0.0
            RawFitsCadence(t,1.0,secondary,.001)
        }
        val a=rows(0,.66)
        val b=rows(20,.36)
        val x=requireNotNull(HunterSecondaryModelShift.evaluate(a,b,0.0,1.0,1.2))
        assertEquals(.66,x.discovery.phase,.005)
        assertEquals(x.discovery.phase,x.validation!!.phase,0.0)
        assertTrue(abs(x.validation.depth)<.01)
        assertNull(HunterSecondaryModelShift.evaluate(b,a,0.0,1.0,1.2))
        val y=requireNotNull(HunterSecondaryModelShift.evaluate(a,rows(20,.66),0.0,1.0,1.2))
        assertEquals(.025,y.validation!!.depth,.002)
    }

    @Test fun uniformDiscProfilesCentralTransitContactAndNoSecondaryByConstruction() {
        val p=requireNotNull(HunterPhysicalTransitProfile.fromBox(2.4,0.0,.11,5e-5))
        assertEquals(1.0,p.exposureProfile(0.0,120.0/86400),1e-12)
        assertEquals(0.0,p.instantaneous(.055),1e-8)
        assertEquals(0.0,p.instantaneous(1.2),0.0)
        assertEquals(1.0,p.shifted(.5).instantaneous(1.2),1e-12)
        assertNull(HunterPhysicalTransitProfile.fromBox(1.0,0.0,.51,.01))
    }
}
