package com.synthesis

import com.synthesis.domain.model.cosmology.BlackHoleTarget
import com.synthesis.domain.model.cosmology.RelativisticBlackHoleProfile
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

class CosmologyScopeRegressionTest {
    @Test fun archivedSpectroscopicReferencesAndIndependentQuadrature() {
        val engine=BigBangCosmologyEngine()
        val jades=engine.epochs.single { it.id=="jwst_jades" }
        assertEquals(14.1793,jades.redshiftZ,0.0)
        assertTrue(jades.referenceSource.contains("10.3847/1538-4357/adbf1b"))
        assertTrue(engine.epochs.single { it.id=="jwst_mom_z14" }.referenceSource.contains("10.33232/001c.156033"))
        // Independent scipy.integrate.quad in z (distances) and a (ages).
        listOf(Triple(1.0,3400.9359791115467,5.840746999467065),
            Triple(14.1793,10338.305341003115,.2895798500852475),
            Triple(1100.0,13866.260100202508,.0003655404278929649)).forEach { (z,d,a) ->
            val x=engine.evaluateAtRedshift(z)
            assertEquals(d,x.comovingDistanceMpc,1e-5)
            assertEquals(a,x.ageAtZBillionYears,1e-8)
            assertEquals(1.0,x.luminosityDistanceMpc/x.angularDiameterDistanceMpc/((1+z)*(1+z)),1e-12)
        }
    }

    @Test fun cancellationReachesTheIntegrationLoop() {
        class Halt:RuntimeException()
        val engine=BigBangCosmologyEngine()
        var n=0
        assertThrows(Halt::class.java) {
            engine.evaluateAtRedshift(1100.0) { if (++n==2) throw Halt() }
        }
        assertEquals(2,n)
        val curve=engine.computeExpansionCurve(48) { throw Halt() }
        assertThrows(Halt::class.java) { curve[1] }
    }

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
