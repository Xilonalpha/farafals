package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
class HunterHeldoutStackTest {
    @Test fun unequalErrorsAndUnknownSectorCovarianceAreNotCalledIndependent() {
        val x=requireNotNull(HunterHeldoutStack.combine(listOf(
            HunterHeldoutStack.Measurement(2, 1.0, 1.0),
            HunterHeldoutStack.Measurement(4, 3.0, 2.0))))
        assertEquals(1.4,x.depth,1e-14)
        assertEquals(1.2,x.covarianceAgnosticConditionalErrorUpperBound,1e-14)
        assertEquals(kotlin.math.sqrt(.8),x.independenceOnlyConditionalError,1e-14)
        assertEquals(listOf(2,4),x.sectors)
        assertEquals(1.0,x.minimumDepth,0.0)
        assertEquals(3.0,x.maximumDepth,0.0)
    }
    @Test fun duplicateSectorCannotBeCountedAsAdditionalEvidence() {
        val m=HunterHeldoutStack.Measurement(1,1.0,1.0)
        assertNull(HunterHeldoutStack.combine(listOf(m,m)))
        assertNull(HunterHeldoutStack.combine(listOf(m.copy(conditionalError=0.0))))
        assertNull(HunterHeldoutStack.combine(emptyList()))
    }

    @Test fun jointReviewStacksAllSectorsWithoutMovingFixedATiming() {
        val period=1.0;val epoch=.3;val duration=.09;val dt=120.0/86400
        val transit=HunterJointTransitDiagnostic.FixedTransit(period,epoch,duration)
        fun sector(id:Int,start:Double,depth:Double)=HunterHeldoutStack.SectorInput(id,
            (0..1000).map{i->val t=start+i*.013
                RawFitsCadence(t,1.0,.1+.001*(t-start)-depth*transit.exposureProfile(t,dt),.0008)})
        val discovery=listOf(HunterHeldoutStack.SectorInterval(1,-15.0,-1.0))
        val b=listOf(sector(2,1.0,.0001),sector(3,15.0,.0002))
        val noise=HunterCorrelatedTransitDiagnostic.Noise(.0004,.02)
        val r=HunterHeldoutStack.coherentReview(discovery,b,period,epoch,duration,dt,noise)
        assertTrue(r.allSelectedSectorsFit)
        assertEquals(2,r.sectors.size)
        val primary=requireNotNull(r.phases.first().signedDepth)
        assertTrue(primary.depth in .0001.. .0002)
        assertEquals(2,r.phases.first().leaveOneSectorOut.size)
        assertEquals(.0002,r.phases.first().leaveOneSectorOut[0].depth,1e-10)
        assertEquals(.0001,r.phases.first().leaveOneSectorOut[1].depth,1e-10)
        assertTrue(r.phases.drop(1).all { kotlin.math.abs(it.signedDepth!!.depth)<1e-10 &&
            it.primaryMinusControl!!.depth in .0001.. .0002 })
        assertFalse(HunterHeldoutStack.coherentReview(discovery,listOf(b[0],b[0]),period,epoch,duration,dt,noise).allSelectedSectorsFit)
        assertEquals("OVERLAPPING_A_B_OR_SECTOR_EXPOSURES",
            HunterHeldoutStack.coherentReview(discovery,listOf(sector(5,-3.0,.0001)),period,epoch,duration,dt,noise).status)
        val bad=b[1].copy(rows=b[1].rows.take(4))
        val partial=HunterHeldoutStack.coherentReview(discovery,listOf(b[0],bad),period,epoch,duration,dt,noise)
        assertFalse(partial.allSelectedSectorsFit)
        assertEquals(2,partial.sectors.size)
        assertNotNull(partial.sectors[0].fit)
        assertTrue(partial.phases.isEmpty())
    }
}
