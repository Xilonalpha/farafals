package com.synthesis

import com.synthesis.viewmodel.exoplanet.AdvancedModuleGroup
import com.synthesis.viewmodel.exoplanet.AdvancedTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedModuleRegistryTest {
    @Test fun allRoutesResolveToExactlyOneOfTwentyTwoCatalogModules() {
        val modules = AdvancedTab.catalogModules
        val aliases = mapOf(
            AdvancedTab.PLATO_SEISMOLOGY to AdvancedTab.PLATO_ASTEROSEISMOLOGY,
            AdvancedTab.JWST_SPECTRA to AdvancedTab.JWST_SPECTROSCOPY,
            AdvancedTab.DILUTION_RESCUE to AdvancedTab.FALSE_POSITIVE_RESCUE,
            AdvancedTab.HARMONIC_STITCH to AdvancedTab.HARMONIC_STITCHER,
            AdvancedTab.LIVE_SKY_RADAR to AdvancedTab.SKY_RADAR
        )
        assertEquals(27, AdvancedTab.entries.size)
        assertEquals(22, modules.size)
        assertEquals(22, modules.distinct().size)
        assertEquals(setOf(AdvancedTab.BLACK_HOLES, AdvancedTab.BIG_BANG_COSMOLOGY, AdvancedTab.SPACE_WEATHER),
            modules.filter { it.isFreeTier }.toSet())
        aliases.forEach { (alias, target) ->
            assertNull(alias.catalogGroup)
            assertEquals(target, alias.canonicalModule())
        }
        assertEquals(modules.toSet(), AdvancedTab.entries.map { it.canonicalModule() }.toSet())
        assertTrue(modules.all { it.canonicalModule() == it })
        assertEquals(mapOf(AdvancedModuleGroup.OBSERVATION to 9, AdvancedModuleGroup.PLANETARY to 11,
            AdvancedModuleGroup.COSMOLOGY to 2), modules.groupingBy { it.catalogGroup }.eachCount())
        assertEquals(AdvancedModuleGroup.PLANETARY, AdvancedTab.TECHNOSIGNATURES.catalogGroup)
    }
}
