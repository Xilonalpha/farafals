package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterResidualsTest {
    @Test fun depthEvidenceDoesNotVetoDeepSignalsAndResidualPolicyIsUnchanged() {
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(99.999))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(1.0))
        assertEquals("SHALLOW_FITTED_SIGNAL_NOT_PLANET_CONFIRMATION", HunterResiduals.depthEvidence(75.0))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(100.0))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(30_000.0))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(30_000.1))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(37_223.1455706801))
        assertEquals(HunterResiduals.DepthGate.WITHIN, HunterResiduals.depthGate(Math.nextDown(1_000_000.0)))
        assertEquals(HunterResiduals.DepthGate.ABOVE_RANGE, HunterResiduals.depthGate(1_000_000.0))
        assertEquals(HunterResiduals.DepthGate.ABOVE_RANGE, HunterResiduals.depthGate(1_000_000.1))
        assertEquals(HunterResiduals.DepthGate.INVALID, HunterResiduals.depthGate(0.0))
        assertEquals(HunterResiduals.DepthGate.INVALID, HunterResiduals.depthGate(-500.0))
        assertEquals(HunterResiduals.DepthGate.INVALID, HunterResiduals.depthGate(Double.POSITIVE_INFINITY))
        assertEquals("DEEP_FITTED_SIGNAL_NOT_PLANET_CONFIRMATION", HunterResiduals.depthEvidence(37_223.1455706801))
        assertEquals("WITHIN_DEPTH_GATE_NOT_PLANET_CONFIRMATION", HunterResiduals.depthEvidence(30_000.0))
        assertEquals("OUTSIDE_DEPTH_GATE", HunterResiduals.depthEvidence(1_000_000.0))
        assertEquals(HunterResiduals.DepthGate.INVALID, HunterResiduals.depthGate(Double.NaN))
        val rows = List(400) { RawFitsCadence(1000 + it / 60.0, 1.0, .01) }
        assertEquals(HunterResiduals.ResidualGate.LOW_RETENTION,
            HunterResiduals.residualGate(rows.take(259), rows, 400))
        assertEquals(HunterResiduals.ResidualGate.WITHIN,
            HunterResiduals.residualGate(rows.take(260), rows, 400))
        assertEquals(HunterResiduals.ResidualGate.NO_PROGRESS,
            HunterResiduals.residualGate(rows.take(260), rows.take(261), 400))
        assertFalse(HunterResiduals.progresses(rows.take(259), rows, 400))
        assertTrue(HunterResiduals.progresses(rows.take(260), rows, 400))
    }

    @Test fun masksOnlyFixedTransitWindowsAndKeepsOriginalSamples() {
        val known = HunterEphemeris(42, 2.0, 1000.0, 2.0)
        val rows = (0..1000).map { i -> RawFitsCadence(1000 + i / 120.0, 1.0, i / 1e5, .001) }
        val remaining = HunterResiduals.apply(rows, listOf(known))
        assertTrue(HunterResiduals.usable(remaining, rows.size))
        assertTrue(remaining.size < rows.size)
        assertTrue(remaining.all { it in rows })
        assertTrue(remaining.none { kotlin.math.abs(Math.IEEEremainder(it.btjd - known.epochBtjd, known.periodDays)) <= 2.0 / 24 })
        assertEquals(remaining, HunterResiduals.apply(remaining, listOf(known)))
        assertFalse(HunterResiduals.usable(remaining.take(300), rows.size))
    }

    @Test fun exhaustedLegacyCursorCannotBlockNewSearchButNewCheckpointResumes() {
        val pair = HunterSectorPair.SOUTH_97_98
        val oldScope = "scope_${pair.name}_"
        val newScope = HunterResiduals.checkpointScope(pair)
        val historic = mapOf(oldScope + "cursor" to 999_999_999L, oldScope + "digest" to "same")
        assertNotEquals(oldScope, newScope)
        assertEquals(0L, HunterResiduals.resumeCursor(historic[newScope + "digest"] as? String, "same",
            historic[newScope + "cursor"] as? Long ?: 0L))
        assertEquals(42L, HunterResiduals.resumeCursor("same", "same", 42))
        assertEquals(0L, HunterResiduals.resumeCursor("old", "new", 42))
    }

    @Test fun workBoundDependsOnGridAndCadencesNotFixedPassCount() {
        val light = HunterResiduals.SearchBudget()
        var fitCount = 0
        while (light.reserve(800, 12.0, .6, 8.0)) fitCount++
        assertTrue(fitCount > 3)
        val heavy = HunterResiduals.SearchBudget()
        var heavyCount = 0
        while (heavy.reserve(3800, 27.0, .6, 8.0)) heavyCount++
        assertTrue(heavyCount in 1 until fitCount)
        assertTrue(light.spent <= HunterResiduals.MAX_GRID_WORK && heavy.spent <= HunterResiduals.MAX_GRID_WORK)
        assertFalse(heavy.reserve(3800, Double.NaN, .6, 8.0))
    }

    @Test fun exactLegacyCohortResumesThrough2955WithoutUsingGlobalCounter() {
        // Cursor-policy fixture only: these are ordinal keys, not observations or target TICs.
        val roster = (1L..3050L).toList()
        assertEquals(HunterResiduals.ReplayProgress(2955, 0), HunterResiduals.replayProgress(roster, 2955, 0))
        assertEquals(HunterResiduals.ReplayProgress(2955, 1250), HunterResiduals.replayProgress(roster, 2955, 1250))
        assertEquals(HunterResiduals.ReplayProgress(2955, 2955), HunterResiduals.replayProgress(roster, 2955, 3000))
    }

    @Test fun harmonicMaskFollowsPhysicalPeriodAndDoesNotMaskInterleavedSamples() {
        val archive = HunterEphemeris(42, 4.0, 1000.0, 2.0)
        val halfAlias = archive.copy(periodDays = 2.0)
        val match = checkNotNull(HunterTceMatcher.compare(halfAlias, archive, 1000.0, 1020.0))
        assertEquals(2, match.multiplier)
        val physical = HunterResiduals.knownTransitMask(halfAlias, archive, match)
        val rows = listOf(1000.0, 1002.0, 1004.0).map { RawFitsCadence(it, 1.0, 0.0) }
        assertEquals(listOf(1002.0), HunterResiduals.apply(rows, listOf(physical)).map { it.btjd })
        assertTrue(HunterResiduals.apply(rows, listOf(halfAlias)).isEmpty())
    }

    @Test fun determinesPeriodEnvelopeByBothSpansAndGridResolution() {
        val single = checkNotNull(HunterResiduals.periodWindow(26.0, 25.0, 1))
        assertEquals(12.5, single.maximum, 1e-10)
        val discoveryOnly = checkNotNull(HunterResiduals.periodWindow(26.0, 26.0, 1))
        val interruptedValidation = checkNotNull(HunterResiduals.periodWindow(26.0, 14.0, 1))
        assertEquals(13.0, discoveryOnly.maximum, 1e-10)
        assertEquals(7.0, interruptedValidation.maximum, 1e-10)
        assertTrue(interruptedValidation.gridPoints < discoveryOnly.gridPoints)
        assertTrue(single.gridPoints in 220..4096)
        val multi = checkNotNull(HunterResiduals.periodWindow(54.0, 51.0, 2))
        assertEquals(17.0, multi.maximum, 1e-10)
        assertEquals(4, multi.events)
        assertEquals(4096, multi.gridPoints)
        val hugeGap = checkNotNull(HunterResiduals.periodWindow(730.0, 730.0, 1))
        assertEquals(365.0, hugeGap.maximum, 1e-10)
        assertTrue(hugeGap.gridPoints > 4096)
        assertFalse(HunterResiduals.SearchBudget().reserve(12000, hugeGap))
        assertTrue(HunterResiduals.SearchBudget(HunterResiduals.MULTI_GRID_WORK).reserve(1000,
            checkNotNull(HunterResiduals.periodWindow(95.0, 94.0, 1))))
        assertNull(HunterResiduals.periodWindow(25.0, .9, 2))
        assertTrue(multi.gridDriftDays <= .075 && hugeGap.gridDriftDays <= .075)
        val budget = HunterResiduals.SearchBudget(HunterResiduals.MULTI_GRID_WORK)
        assertTrue(budget.reserve(7000, multi))
        assertTrue(budget.spent <= HunterResiduals.MULTI_GRID_WORK)
    }

    @Test fun holdsOutDisjointSectorsForMultiSectorRoster() {
        val profile = HunterSectorPair.SOUTH_9_12
        val products = (profile.discovery + profile.validation).map { HunterProduct(42, it, "$it.fits") }
        val groups = HunterPair(products.take(2), products.drop(2))
        assertEquals(listOf(9,10), groups.discovery.map { it.sector })
        assertEquals(listOf(11,12), groups.validation.map { it.sector })
        assertTrue(groups.multi)
        assertThrows(IllegalArgumentException::class.java) {
            HunterPair(groups.discovery, listOf(groups.discovery.last()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            HunterPair(groups.discovery, listOf(groups.validation.first().copy(tic = 43)))
        }
    }

    @Test fun noUncheckedUnknownMaskAndResidualNeedsExtraEpoch() {
        assertFalse(HunterResiduals.canMask(false, false))
        assertTrue(HunterResiduals.canMask(true, false))
        assertTrue(HunterResiduals.canMask(false, true))
        assertTrue(HunterResiduals.coveragePass(1, 3))
        assertFalse(HunterResiduals.coveragePass(2, 3))
        assertTrue(HunterResiduals.coveragePass(2, 4))
        assertTrue(HunterResiduals.minimumSde(2) >= HunterResiduals.minimumSde(1))
    }
}
