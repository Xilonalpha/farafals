package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterWindowEvidenceTest {
    @Test fun priorityMeasuresDisjointAContrastsWithoutImputingMissingNoiseOrCoverage(){
        // Two brackets separated by an entire missing reference block.
        // Explicit arithmetic fixture; not a detection or independent controls.
        val rows=(listOf(0.0,4.0)).flatMapIndexed{index,start->
            listOf(0.0,.2,.6,.9,1.1,1.3,1.6,1.8).mapIndexed{i,offset->
                val flux=if(i in 2..5)-(100+200*index)*1e-6 else 0.0
                RawFitsCadence((start+offset)/24,1+flux,flux,.0001)
            }
        }
        val p=checkNotNull(HunterWindowEvidence.photometryPriority(rows))
        val one=p.scenarios.first()
        assertEquals(3L,one.timeBaselineBlocks)
        assertEquals(2L,one.blocksWithAnyCadence)
        assertEquals(2L,one.bracketedBlocks)
        assertEquals(8L,one.bracketedInsideCadences)
        assertEquals(8L,one.bracketedBaselineCadences)
        assertEquals(200.0,one.medianSignedContrastPpm!!,1e-9)
        assertEquals(148.26,one.empiricalContrastMadPpm!!,1e-9)
        assertEquals(kotlin.math.sqrt(.5)*100,one.medianConditionalWhiteErrorPpm!!,1e-9)
        assertEquals(100/148.26,one.illustrative100PpmContrastRatio!!,1e-9)
        val missing=rows.toMutableList().apply{this[0]=this[0].copy(fluxError=null)}
        val q=checkNotNull(HunterWindowEvidence.photometryPriority(missing))
        assertEquals("UNWEIGHTED_MISSING_OR_INVALID_ERRORS",q.weighting)
        assertEquals(148.26,q.scenarios.first().empiricalContrastMadPpm!!,1e-9)
        assertNull(q.scenarios.first().medianConditionalWhiteErrorPpm)
        assertNull(q.scenarios.first().illustrative100PpmContrastRatio)
        assertNull(HunterWindowEvidence.photometryPriority(rows.reversed()))
    }

    @Test fun halfStepLogBoundHasCorrectDimensionsAndDiffersFromFullStep() {
        val window = checkNotNull(HunterResiduals.periodWindow(54.0, 51.0, 2))
        val r = checkNotNull(HunterWindowEvidence.resolution(window,54.0,2.0,0.5,256))
        assertEquals(11.25,r.phaseBinMinutes,1e-10)
        assertEquals(30.0 / 11.25,r.durationInPhaseBins,1e-10)
        assertEquals(54.0 * 1440 * Math.expm1(kotlin.math.ln(window.maximum / window.minimum) /
            (2*(window.gridPoints-1))),r.maxHalfStepTimingDriftMinutes,1e-9)
        assertTrue(r.maxHalfStepTimingDriftMinutes < window.gridDriftDays * 720)
        assertNull(HunterWindowEvidence.resolution(window,54.0,0.35,0.5,256))
    }

    @Test fun twoCentersOnSameHalfAndMissingBracketsMustRemainDistinguishable() {
        val e = HunterEphemeris(1L,2.0,1000.0,2.4)
        val syntheticGeometry = listOf(999.97,999.99,999.99,
            1001.93,1001.98,1002.02,1002.07,1004.01,1005.98,1006.02)
            .map { RawFitsCadence(it,1.0,0.0,0.001) }
        val s = checkNotNull(HunterWindowEvidence.sampling(syntheticGeometry,e))
        assertEquals(HunterWindowEvidence.Sampling(4,1,3,2,1,7,0,1),s)
        assertNull(HunterWindowEvidence.sampling(syntheticGeometry.reversed(),e))
    }

    @Test fun comparesMaskedSamplingWithoutCallingItNonDetection() {
        val e = HunterEphemeris(1L,2.0,1000.0,2.4)
        val rows = (0..1000).map { RawFitsCadence(999.7 + it / 110.0,1.0,0.0) }
        val baseline = checkNotNull(HunterWindowEvidence.sampling(rows,e))
        val masked = checkNotNull(HunterWindowEvidence.sampling(HunterResiduals.apply(rows,listOf(e)),e))
        assertTrue(baseline.bothHalvesAndAdjacentBaseline > 0)
        assertEquals(0,masked.inWindowCadences)
    }
    @Test fun conflictingFluxOrErrorAtSameCenterDoesNotSupportWindowGeometry() {
        val e = HunterEphemeris(1L, 2.0, 1000.0, 2.4)
        val rows = listOf(999.92,999.94,999.98,1000.02,1000.06,1000.08)
            .map { RawFitsCadence(it,1.0,0.0,0.001) }
        val clean = checkNotNull(HunterWindowEvidence.sampling(rows, e))
        assertEquals(1, clean.bothHalvesAndTwoBaselineCentersOnEachSide)
        for (different in listOf(rows[2].copy(detrendedFlux = 0.01), rows[2].copy(fluxError = 0.004))) {
            val conflicted = rows.toMutableList().apply { add(3,different) }
            val forward = checkNotNull(HunterWindowEvidence.sampling(conflicted,e))
            val swap = conflicted.toMutableList().apply { this[2] = different; this[3] = rows[2] }
            assertEquals(forward, HunterWindowEvidence.sampling(swap,e))
            assertEquals(1, forward.conflictingTimestampGroups)
            assertEquals(1, forward.inWindowCadences)
            assertEquals(0, forward.bothHalvesSampled)
        }
    }

}
