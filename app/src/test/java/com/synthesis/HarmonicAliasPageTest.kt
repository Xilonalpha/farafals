package com.synthesis

import com.synthesis.domain.model.exoplanet.HarmonicObservedRecipe
import com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine
import com.synthesis.engine.exoplanet.observedHarmonicPage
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
        assertEquals(0.0, observed.solutionConfidence, 0.0)
    }

    @Test fun maxRepresentableIndexDoesNotWrapOrMaterializeAFullRange() {
        assertEquals(listOf(Int.MAX_VALUE - 1, Int.MAX_VALUE),
            observedHarmonicPage(observed, Int.MAX_VALUE - 1).map { it.harmonicIndexK })
        assertThrows(IllegalArgumentException::class.java) { observedHarmonicPage(observed, 0) }
    }
}
