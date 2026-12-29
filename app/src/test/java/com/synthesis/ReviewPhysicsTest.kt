package com.synthesis

import com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine
import com.synthesis.engine.physics.AstrophysicsConstants as Physics
import com.synthesis.viewmodel.exoplanet.AdvancedTab
import com.synthesis.viewmodel.exoplanet.inputNote
import org.junit.Assert.*
import org.junit.Test

class ReviewPhysicsTest {
    @Test fun solarSystemReferenceValues() {
        assertEquals(1.0, Physics.semiMajorAxisAu(1.0,365.2569), 0.00001)
        assertEquals(254.6, Physics.equilibriumTempK(5772.0,1.0,1.0), 0.3)
        assertEquals(1.0, Physics.earthRadiusFromTransitDepth(1.0,84.05), 0.001)
        assertTrue(Physics.earthRadiusFromTransitDepth(1.0,1000001.0).isNaN())
        assertTrue(Physics.semiMajorAxisAu(1.0,0.0).isNaN())
    }

    @Test fun twoBodyScalingAndAliases() {
        val a = Physics.semiMajorAxisAu(1.0,10.0)
        assertEquals(2*a,Physics.semiMajorAxisTwoBodyAu(1.0,1.0,20.0),1e-10)
        val rows=MultiSectorHarmonicStitcherEngine().stitchHarmonics(
            "fixture","1",100.0,"1",160.0,"3",1.0,1.0,5772.0,
            listOf(100.0 to 160.0),4).candidateHarmonics
        assertEquals(listOf(60.0,30.0,20.0,15.0),rows.map { it.periodDays })
        assertTrue(rows.none { it.isRuledOutBySurveyCoverage })
    }

    @Test fun localInputsHaveProvenance() {
        for (tab in listOf(AdvancedTab.SKY_RADAR,AdvancedTab.JWST_SPECTRA,
            AdvancedTab.TECHNOSIGNATURES,AdvancedTab.DILUTION_RESCUE,
            AdvancedTab.PLATO_SEISMOLOGY,AdvancedTab.EXOMOON_OCEANS)) {
            assertFalse(tab.inputNote().isNullOrBlank())
        }
        assertNull(AdvancedTab.MAST_SYNC.inputNote())
    }
}
