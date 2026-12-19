package com.synthesis

import com.synthesis.domain.model.cosmology.BlackHoleTarget
import com.synthesis.domain.model.cosmology.ShadowDistanceKind
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.engine.exoplanet.DilutionDeBlenderEngine
import com.synthesis.engine.exoplanet.ExomoonTidalOceanEngine
import com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class AdvancedEngineIdentitiesTest {
    @Test fun archivedSchwarzschildFixtureHasKnownRadiusRatiosAndRejectsLuminosityDistanceForShadow() {
        val engine = BlackHoleRelativityEngine()
        val target = BlackHoleTarget(massSolar = 1.0, distanceMpc = 1.0, spinParameterAStar = 0.0)
        val p = engine.computeRelativisticProfile(target)
        assertEquals(p.schwarzschildRadiusKm, p.eventHorizonRadiusKm, 1e-10)
        assertEquals(3.0, p.iscoRadiusKm / p.eventHorizonRadiusKm, 1e-10)
        assertEquals(1.5, p.photonSphereRadiusKm / p.eventHorizonRadiusKm, 1e-10)
        assertNull(engine.computeRelativisticProfile(target.copy(distanceKind = ShadowDistanceKind.LUMINOSITY)).shadowDiameterMicroArcsec)
    }

    @Test fun flatFriedmannDistanceAgreesWithIndependentMidpointIntegral() {
        val z = 1.0
        val n = 20_000
        val dz = z / n
        val integral = (0 until n).sumOf { i ->
            val t = 1 + (i + 0.5) * dz
            dz / sqrt(9.2e-5 * t.pow(4) + 0.315 * t.pow(3) + 0.684908)
        }
        val s = BigBangCosmologyEngine().evaluateAtRedshift(z)
        assertEquals(299792.458 / 67.4 * integral, s.comovingDistanceMpc, 0.001)
        assertEquals(4.0, s.luminosityDistanceMpc / s.angularDiameterDistanceMpc, 1e-10)
        assertEquals(1.0, s.matterDensityFractionAtZ + s.radiationFractionAtZ + s.darkEnergyFractionAtZ, 1e-10)
    }

    @Test fun equalFluxBlendDoublesDepthButDoesNotMeasureComposition() {
        val engine = DilutionDeBlenderEngine()
        val r = engine.deblendCandidate("example", "", "model", 1000.0, 9.0, 9.0, 0.0, 1.0)
        assertEquals(0.5, r.dilutionCorrectionFactor, 1e-12)
        assertEquals(2000.0, r.trueTransitDepthPpm, 1e-10)
        assertFalse(r.isRescuedToRockyPlanet)
        val impossible = engine.deblendCandidate("example", "", "model", 600000.0, 9.0, 9.0, 0.0, 1.0)
        assertTrue(impossible.trueTransitDepthPpm.isNaN())
    }

    @Test fun harmonicCoverageWithoutSensitivityNeverRulesOutAnAlias() {
        val r = MultiSectorHarmonicStitcherEngine().stitchHarmonics("example", "", 1000.0, "S1",
            1020.0, "S2", 1.0, 1.0, 5772.0, listOf(1005.0 to 1015.0), maxHarmonicK = 4)
        assertEquals(listOf(20.0,10.0,20.0/3.0,5.0), r.candidateHarmonics.map { it.periodDays })
        assertTrue(r.candidateHarmonics.none { it.isRuledOutBySurveyCoverage })
    }

    @Test fun lowEccentricityTidalHeatScalesQuadratically() {
        val engine = ExomoonTidalOceanEngine()
        fun heat(e: Double) = engine.analyzeExomoonAndTidalOcean("example", "planet", "star",
            1.0, 1.0, 5.2, 0.008, 0.24, 671100.0, e, 100.0).tidalHeatFluxWattsM2
        assertEquals(0.0, heat(0.0), 0.0)
        assertEquals(4.0, heat(0.02) / heat(0.01), 1e-12)
    }
}
