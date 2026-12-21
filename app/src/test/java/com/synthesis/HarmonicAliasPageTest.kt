package com.synthesis

import com.synthesis.domain.model.exoplanet.HarmonicObservedRecipe
import com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine
import com.synthesis.engine.exoplanet.observedHarmonicPage
import com.synthesis.engine.exoplanet.independentTimingResiduals
import org.junit.Assert.*
import org.junit.Test

class HarmonicAliasPageTest {
    private val first = Triple(1, 1500.0, "FITS-A")
    private val second = Triple(2, 1900.0, "FITS-B")
    private val third = Triple(3, 2100.1, "FITS-C")
    private val observed = MultiSectorHarmonicStitcherEngine().stitchHarmonics(
        "fixture", "1", first.second, "S1", second.second, "S2",
        Double.NaN, Double.NaN, Double.NaN, maxHarmonicK = 1, allowUnknownStellar = true,
        observedRecipe = HarmonicObservedRecipe(first, second, listOf(first, second, third)),
    )

    @Test fun consecutivePagesCrossFormerBoundaryWithoutDroppingAnyIndex() {
        val pages = observedHarmonicPage(observed, 176) + observedHarmonicPage(observed, 201)
        assertEquals((176..225).toList(), pages.map { it.harmonicIndexK })
        assertEquals(400.0 / 201, pages[25].periodDays, 0.0)
        assertTrue(pages.all { !it.isRuledOutBySurveyCoverage })
        assertTrue(pages.all { it.timingResidualsMinutes.keys == setOf(3) })
        assertEquals(400.0, observed.referenceAliasPeriodDays, 0.0)
        assertTrue(observed.referenceSemiMajorAxisAu.isNaN())
    }

    @Test fun maxRepresentableIndexDoesNotWrapOrMaterializeAFullRange() {
        assertEquals(listOf(Int.MAX_VALUE - 1, Int.MAX_VALUE),
            observedHarmonicPage(observed, Int.MAX_VALUE - 1).map { it.harmonicIndexK })
        assertThrows(IllegalArgumentException::class.java) { observedHarmonicPage(observed, 0) }
    }

    @Test fun timingDiagnosticsAreSignedAndDoNotAssignAmbiguousCycles() {
        val p = 10.0
        val later = Triple(2, 1520.0, "FITS-B")
        val early = Triple(3, 1489.75, "FITS-C")
        val late = Triple(4, 1530.125, "FITS-D")
        val tie = Triple(5, 1545.0, "FITS-E")
        val sameCycle = Triple(6, 1520.01, "FITS-F")
        val duplicateSourceA = Triple(7, 1550.0, "FITS-G")
        val duplicateSourceB = Triple(8, 1560.0, "FITS-G")
        val rows = listOf(first, later, early, late, tie, sameCycle, duplicateSourceA, duplicateSourceB)
        assertEquals(mapOf(3 to -360.0, 4 to 180.0), independentTimingResiduals(first, later, p, rows))
    }

    @Test fun sameProductOrInconsistentRecipeCannotSeedAnObservedPair() {
        fun tryRecipe(b: Triple<Int, Double, String>, listed: List<Triple<Int, Double, String>>) =
            MultiSectorHarmonicStitcherEngine().stitchHarmonics("fixture", "1",
                first.second, "S1", second.second, "S2", Double.NaN, Double.NaN, Double.NaN,
                allowUnknownStellar = true, observedRecipe = HarmonicObservedRecipe(first, b, listed))
        val sameSource = second.copy(third = first.third)
        val mismatchedEpoch = second.copy(second = second.second + 1)
        listOf(tryRecipe(sameSource, listOf(first, sameSource)),
            tryRecipe(mismatchedEpoch, listOf(first, mismatchedEpoch))).forEach {
            assertNull(it.observedRecipe)
            assertTrue(it.candidateHarmonics.isEmpty())
            assertTrue(it.referenceAliasPeriodDays.isNaN())
        }
    }

    @Test fun coverageWindowsAndOneDisplayedAliasDoNotProveAnythingAboutExclusion() {
        val out = MultiSectorHarmonicStitcherEngine().stitchHarmonics("fixture", "1",
            first.second, "S1", second.second, "S2", 1.0, 1.0, 5772.0,
            monitoredGaps = listOf(1510.0 to 1890.0), maxHarmonicK = 1)
        assertEquals("COVERAGE_ONLY_NO_DETECTION_TEST", out.coverageStatus)
        assertEquals(400.0, out.referenceAliasPeriodDays, 0.0)
        assertEquals(1, out.maxHarmonicKChecked)
        assertFalse(out.candidateHarmonics.single().isRuledOutBySurveyCoverage)
        assertNull(out.candidateHarmonics.single().ruleOutReason)
    }
}
