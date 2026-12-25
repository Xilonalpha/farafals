package com.synthesis.engine.xilon

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class HunterTimingStabilityTest {
    private val states=List(4){"SHADOW_LOCAL_ONLY"}
    private fun pt(p:Double,t:Double)=HunterTimingStabilityPoint(p,t,t,0.0,1e-5,p/1024,12)
    @Test fun projectedCovarianceIncludesSignedCrossTermAndBothCycleDirections() {
        val full=pt(2.0,1000.0)
        val reps=listOf(pt(1.999,1000.004),pt(2.001,999.996),pt(1.998,1000.008),pt(2.002,999.992))
        val s=HunterTimingStability.fromDeletions(full,reps,states)
        assertEquals("A_BLOCK_STABILITY_DESCRIPTIVE_NOT_CI",s.state)
        val vp=requireNotNull(s.variancePeriod); val vt=requireNotNull(s.varianceAnchor)
        val c=requireNotNull(s.covariancePeriodAnchor)
        assertTrue(c<0); assertTrue(c*c<=vp*vt+1e-20)
        for(k in listOf(-100.0,-5.0,0.0,5.0,100.0)) {
            val x=requireNotNull(s.project(1000+k*2))
            assertEquals(k,x.cycle,0.0)
            assertEquals(sqrt(max(0.0,vt+k*k*vp+2*k*c))*1440,x.conditionalScaleMinutes,1e-8)
            assertTrue(x.minOffsetMinutes<=0 && x.maxOffsetMinutes>=0)
        }
        // Strong anticorrelation around k=4 is near cancellation.
        assertTrue(requireNotNull(s.project(1008.0)).conditionalScaleMinutes<1e-6)
        assertNull(s.project(Double.NaN));assertNull(s.project(Double.MAX_VALUE))
    }
    @Test fun incompleteAndInvalidDeletionSetsHaveNoCovarianceOrPrediction() {
        val full=pt(2.0,1000.0); val valid=List(4){full}
        for(s in listOf(
            HunterTimingStability.fromDeletions(full,valid.take(3),states),
            HunterTimingStability.fromDeletions(full,valid,states.take(3)),
            HunterTimingStability.fromDeletions(full,valid,states.dropLast(1)+"UNSEARCHED_BUDGET"),
            HunterTimingStability.fromDeletions(full,valid.dropLast(1)+pt(Double.NaN,1000.0),states))) {
            assertNull(s.variancePeriod); assertNull(s.covariancePeriodAnchor);assertNull(s.project(1020.0))
        }
    }
    @Test fun actualAOnlyRefinementUsesFrozenSeedAndCancellationAbstains() {
        val rows=List(1600){i->
            val t=1000.0+i*.004
            val phase=abs(Math.IEEEremainder((t-1000.021)/.95,1.0))
            RawFitsCadence(t,100.0,if(phase<.02) -.003 else 0.0,.001)
        }
        val a=HunterCoherentShadow.searchSingleDiscovery(rows,.95,.6,2.0,.038)
        assertNotNull(a.best)
        val s=HunterCoherentShadow.timingStability(rows,.95,.6,2.0,.038,a)
        assertEquals(4,s.deletionStates.size)
        assertEquals(4,s.deletions.size)
        assertEquals("A_BLOCK_STABILITY_DESCRIPTIVE_NOT_CI",s.state)
        assertNotNull(s.project(1010.0))
        assertThrows(java.util.concurrent.CancellationException::class.java){
            HunterCoherentShadow.timingStability(rows,.95,.6,2.0,.038,a){
                throw java.util.concurrent.CancellationException()
            }
        }
        val unavailable=HunterCoherentShadow.timingStability(rows,.95,.6,2.0,.038,
            HunterShadowSearch("NO_POSITIVE_BOX"))
        assertNull(unavailable.project(1010.0))
    }
    @Test fun morphologyReasonDoesNotReplaceAnyVetoOrConfirmBinary() {
        val values=listOf(null,Double.NaN,-1.0,0.0,2.999,3.0,3.001,Double.POSITIVE_INFINITY)
        for(odd in values) for(sec in values) {
            val pass=PlanetHunterPolicy.passesVeto(odd,sec)
            val reason=PlanetHunterPolicy.morphologyEvidenceStatus(odd,sec)
            assertEquals(pass,reason=="PASS")
        }
        assertEquals("MORPHOLOGY_UNAVAILABLE_OR_INVALID",PlanetHunterPolicy.morphologyEvidenceStatus(null,0.96))
        assertEquals("MEASURED_THRESHOLD_BREACH_NOT_EB_CONFIRMATION",PlanetHunterPolicy.morphologyEvidenceStatus(null,3.0))
        assertEquals("MEASURED_THRESHOLD_BREACH_NOT_EB_CONFIRMATION",PlanetHunterPolicy.morphologyEvidenceStatus(3.1,0.0))
    }
}
