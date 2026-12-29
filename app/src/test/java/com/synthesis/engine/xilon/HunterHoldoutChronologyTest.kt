package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterHoldoutChronologyTest {
    @Test fun noUnknownSameOrLaterCatalogueFitCanSupplyAHoldoutMask() {
        assertFalse(HunterWindowEvidence.catalogFitPredatesHoldout(null, 64))
        assertFalse(HunterWindowEvidence.catalogFitPredatesHoldout(0, 64))
        assertFalse(HunterWindowEvidence.catalogFitPredatesHoldout(64, 64))
        assertFalse(HunterWindowEvidence.catalogFitPredatesHoldout(65, 64))
        assertTrue(HunterWindowEvidence.catalogFitPredatesHoldout(63, 64))
    }

    @Test fun distantHoldoutUsesActualEpochDistanceRatherThanDiscoverySpan() {
        val window = HunterResiduals.Window(0.5, 15.0, 1000, 3, 0.01)
        val local = requireNotNull(HunterWindowEvidence.resolution(window, 10.0, 2.0, 1.0, 150))
        val far = requireNotNull(HunterWindowEvidence.holdoutGridHalfStepDriftMinutes(window, 10.0, 3000.0, 3090.0, 3100.0))
        assertEquals(local.maxHalfStepTimingDriftMinutes * 10, far, 1e-10)
        assertNull(HunterWindowEvidence.holdoutGridHalfStepDriftMinutes(window, 10.0, 3000.0, 3100.0, 3000.0))
    }
}
