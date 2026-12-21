package com.synthesis

import com.synthesis.domain.model.cosmology.BlackHoleTarget
import com.synthesis.domain.model.cosmology.RelativisticBlackHoleProfile
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class CosmologyScopeRegressionTest {
    @Test fun curveIsIndexedAndStaysInsideDeclaredRedshiftDomain() {
        val engine = BigBangCosmologyEngine()
        val curve = engine.computeExpansionCurve(Int.MAX_VALUE)
        assertEquals(Int.MAX_VALUE, curve.size)
        assertEquals(1.0 / 1101.0, curve.first().second, 0.0)
        assertEquals(engine.evaluateAtRedshift(1100.0).ageAtZBillionYears, curve.first().first, 1e-12)
        assertTrue(curve.first().first < curve[curve.size / 2].first)
        assertEquals(1.0, curve.last().second, 0.0)
        assertEquals(curve.last(), engine.computeExpansionCurve(1).single())
    }

    @Test fun schwarzschildReferencesAndIndependentGwScenarioAreExplicit() {
        val engine = BlackHoleRelativityEngine()
        val profile = engine.computeRelativisticProfile(
            BlackHoleTarget(massSolar = 65.0, spinParameterAStar = 0.0),
            binaryTotalMassOverrideSolar = 65.0
        )
        assertEquals(sqrt(3.0), profile.zamoCoordinateToProperTimeRatioAt1_5Horizon!!, 1e-14)
        assertEquals(100.0 * (1.0 - sqrt(8.0 / 9.0)), profile.novikovThorneIscoEfficiencyPercent, 1e-12)
        assertTrue(profile.sourceFrameSchwarzschildIscoScaleHz!! > 0.0)
        assertTrue(profile.gwMergerScenarioNote.contains("independentă de masa remanentului"))
        assertNull(RelativisticBlackHoleProfile().zamoCoordinateToProperTimeRatioAt1_5Horizon)
    }
}
