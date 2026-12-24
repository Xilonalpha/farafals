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

    @Test fun conditionalInformationForExplicitPrecisionAndScoreGoalsDoesNotInventDetectionThreshold() {
        fun sector(id:Int,error:Double)=HunterHeldoutStack.SectorJointEvidence(id,
            HunterCorrelatedTransitDiagnostic.FixedJointFit(100,listOf(
                HunterCorrelatedTransitDiagnostic.FixedJointPhase(0.0,2,20,.001,error,null,null))))
        fun review(vararg s:HunterHeldoutStack.SectorJointEvidence)=HunterHeldoutStack.CoherentReview(
            "TEST_ONLY",s.toList(),true,emptyList())
        val d=100e-6
        val one=review(sector(2,200e-6))
        val noGoal=HunterHeldoutStack.detectability(one,d)
        assertEquals("NOT_REQUESTED",noGoal.requirement.status)
        assertNull(noGoal.requirement.additionalIndependentDepthInformation)
        assertEquals(.5,noGoal.conservativeExpectedConditionalScore!!,1e-14)
        assertEquals(25e6,noGoal.actualWithinSectorConditionalInformation!!,1e-5)
        val precision=HunterHeldoutStack.detectability(one,d,HunterHeldoutStack.ObservationGoal(50e-6))
        assertEquals("IDEALIZED_IF_FUTURE_INFORMATION_INDEPENDENT",precision.requirement.status)
        assertEquals(400e6,precision.requirement.targetDepthInformation!!,1e-4)
        assertEquals(375e6,precision.requirement.additionalIndependentDepthInformation!!,1e-4)
        assertEquals(15.0,precision.requirement.equivalentAdditionalCurrentInformationBlocks!!,1e-12)
        val both=HunterHeldoutStack.detectability(one,d,HunterHeldoutStack.ObservationGoal(50e-6,4.0))
        assertEquals(25e-6,both.requirement.targetConditionalDepthError!!,1e-15)
        assertEquals(63.0,both.requirement.equivalentAdditionalCurrentInformationBlocks!!,1e-12)
        val met=HunterHeldoutStack.detectability(one,d,HunterHeldoutStack.ObservationGoal(300e-6))
        assertEquals(true,met.requirement.conditionalGoalMetUnderErrorUpperBound)
        assertEquals(0.0,met.requirement.additionalIndependentDepthInformation!!,0.0)
        val unknown=HunterHeldoutStack.detectability(review(sector(2,100e-6),sector(3,200e-6)),d,
            HunterHeldoutStack.ObservationGoal(50e-6))
        assertEquals("UNAVAILABLE_UNKNOWN_CROSS_SECTOR_DEPENDENCE",unknown.requirement.status)
        assertEquals(125e6,unknown.independenceOnlyDepthInformation!!,1e-4)
        assertEquals(1/(120e-6*120e-6),unknown.conservativeDepthInformationLowerBound!!,1e-4)
        assertNull(unknown.actualWithinSectorConditionalInformation)
        assertNull(unknown.requirement.additionalIndependentDepthInformation)
        assertNull(unknown.requirement.equivalentAdditionalCurrentInformationBlocks)
        assertEquals("INCOMPLETE_SELECTED_SECTOR_COVERAGE",HunterHeldoutStack.detectability(
            one.copy(allSelectedSectorsFit=false),d,HunterHeldoutStack.ObservationGoal(50e-6)).status)
        assertEquals("INCOMPLETE_SELECTED_SECTOR_COVERAGE",HunterHeldoutStack.detectability(one.copy(
            sectors=listOf(sector(2,200e-6).copy(fit=null))),d).status)
        assertEquals("INVALID_REFERENCE_DEPTH",HunterHeldoutStack.detectability(one,Double.NaN).status)
        assertEquals("INVALID_GOAL",HunterHeldoutStack.detectability(one,d,HunterHeldoutStack.ObservationGoal(
            minimumExpectedConditionalScore=Double.POSITIVE_INFINITY)).requirement.status)
        assertEquals("INVALID_GOAL",HunterHeldoutStack.detectability(one,d,HunterHeldoutStack.ObservationGoal()).requirement.status)
        assertEquals("INVALID_SECTOR_COMBINATION",HunterHeldoutStack.detectability(review(
            sector(2,100e-6),sector(2,200e-6)),d).status)
        assertEquals("UNAVAILABLE_CONDITIONAL_INFORMATION",HunterHeldoutStack.detectability(
            review(sector(2,Double.MIN_VALUE)),d).status)
    }

    @Test fun pooledCommonDepthContributionsAccountForUnknownCrossSectorCovariance() {
        fun fit(depth: Double,sigma: Double,cycles: List<HunterCorrelatedTransitDiagnostic.FixedCycleEvidence>) =
            HunterCorrelatedTransitDiagnostic.FixedJointFit(20,listOf(
                HunterCorrelatedTransitDiagnostic.FixedJointPhase(0.0,2,10,depth,sigma,null,null)),
                HunterCorrelatedTransitDiagnostic.FixedCycleConsistency(depth/sigma,1/(sigma*sigma),
                    cycles.sumOf{it.observedScore},cycles))
        fun block(cycle:Long,f:Double,obs:Double,expect:Double,error:Double,leaveDepth:Double,leaveError:Double)=
            HunterCorrelatedTransitDiagnostic.FixedCycleEvidence(cycle,10,5,f,obs,expect,obs-expect,error,leaveDepth,leaveError)
        val a=HunterHeldoutStack.SectorJointEvidence(2,fit(1.0,1.0,listOf(
            block(1,.4,.5,.4,.2,1.2,1.1),block(2,.6,.5,.6,.2,.9,1.1))))
        val b=HunterHeldoutStack.SectorJointEvidence(3,fit(3.0,2.0,listOf(
            block(8,.5,.8,.75,.15,3.2,2.1),block(9,.5,.7,.75,.15,2.8,2.1))))
        val pooled=requireNotNull(HunterHeldoutStack.poolCycles(listOf(a,b)))
        assertEquals(1.4,pooled.primary.depth,1e-14)
        assertEquals(1.4,pooled.sumObservedDepthContribution,1e-14)
        assertEquals(1.4/1.2,pooled.conservativeConditionalScore,1e-14)
        assertEquals(1.4/kotlin.math.sqrt(.8),pooled.independenceOnlyConditionalScore,1e-14)
        assertEquals(1.0,pooled.cycles.sumOf{it.informationFraction},1e-14)
        assertEquals(0.0,pooled.cycles.sumOf{it.commonDepthResidual},1e-14)
        val c=pooled.cycles.first()
        assertEquals(.4,c.observedDepthContribution,1e-14)
        assertEquals(.448,c.expectedDepthContribution,1e-14)
        assertEquals(-.048,c.commonDepthResidual,1e-14)
        val local=.8*kotlin.math.hypot(.2,.4*.2)
        assertEquals(local+.8*.4*.2*2,c.residualErrorUpperBoundUnknownSectorCovariance,1e-14)
        assertEquals(kotlin.math.hypot(local,.8*.4*.2*2),c.independenceOnlyResidualError,1e-14)
        assertEquals(requireNotNull(HunterHeldoutStack.combine(listOf(
            HunterHeldoutStack.Measurement(2,1.2,1.1),HunterHeldoutStack.Measurement(3,3.0,2.0)))).depth,
            c.excludeInnovationBlock!!.depth,1e-14)
        assertNull(HunterHeldoutStack.poolCycles(listOf(a,a)))
        assertNull(HunterHeldoutStack.poolCycles(listOf(a,b.copy(fit=b.fit!!.copy(cycleConsistency=null)))))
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
        val cumulative=requireNotNull(r.pooledCycles)
        assertEquals(r.phases.first().signedDepth!!.depth,cumulative.sumObservedDepthContribution,1e-10)
        assertEquals(1.0,cumulative.cycles.sumOf{it.informationFraction},1e-10)
        assertTrue(cumulative.cycles.all{it.excludeInnovationBlock!=null})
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
