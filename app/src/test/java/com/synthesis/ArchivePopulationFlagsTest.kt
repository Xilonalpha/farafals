package com.synthesis

import com.synthesis.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class ArchivePopulationFlagsTest {
    private fun row(name: String, status: TfopwgDisposition,
                    period: Double? = 10.0, note: String? = "Unvetted catalogue note") =
        ExoplanetCandidate(
            name, "1", status, ExoplanetCatalogSource.TESS,
            period, null, null, 2.0, null, null, 300.0, null, null, null, null,
            null, null, 0.99f, 0.99f, false, false, note, "Transit",
            radiusProvenance = "CATALOG_TRANSIT_RADIUS"
        )

    @Test fun archiveSearchMatchesPlanetAliasesAndDiscoveryMethod() {
        val x = row("Known planet b",TfopwgDisposition.CONFIRMED).copy(
            ticId="TIC 192790476", officialToiId="TOI-2459.01", kicId="KIC 10874614",
            officialKoiId="K00001.01", discoveryMethod="Radial Velocity")
        listOf("known planet b","tic-192790476","TOI 2459.01","kic10874614","K00001.01","radial velocity","")
            .forEach { q -> assertTrue(q,matchingArchiveSearch(q)(x)) }
        assertFalse(matchingArchiveSearch("astrometry")(x))
        assertFalse(matchingArchiveSearch("-")(x))
    }

    @Test fun explicitCatalogDispositionsDriveSelectedScenario() {
        val examples = listOf(
            row("TOI-2459 b",TfopwgDisposition.CP,19.1),
            row("TOI-1338 b",TfopwgDisposition.CP,95.0),
            row("TOI-2404.01",TfopwgDisposition.PC,20.36),
            row("TOI-5171.01",TfopwgDisposition.PC,1.0),
            row("known previously",TfopwgDisposition.KP),
            row("archive planet",TfopwgDisposition.CONFIRMED)
        ).map { archivePopulationFlags(it) }
        assertEquals(4,examples.count { it.confirmed })
        assertEquals(2,examples.count { it.unvetted })
        assertEquals(0,examples.count { it.hasScreeningFlag })
        assertFalse(archivePopulationFlags(row("generic",TfopwgDisposition.UNKNOWN)
            .copy(catalogSource=ExoplanetCatalogSource.CONFIRMED_BENCHMARK)).confirmed)
        // The labels and numbers above are classification fixtures, not a catalog snapshot.
    }

    @Test fun genericCatalogNotesDoNotTriggerAnomaliesAndCoordinatesAreNotNeededForCount() {
        val notes = List(35) { index -> row("unvetted $index", TfopwgDisposition.PC, null,
            if (index % 2 == 0) "NASA TOI LIVE (PC)" else "Habitable Zone Candidate") }
        val usp = row("confirmed USP", TfopwgDisposition.CP,0.999)
            .copy(planetRadiusEarth=null,planetMassEarth=null)
        val flags = (notes + usp).map { archivePopulationFlags(it) }
        assertEquals(35,flags.count { it.unvetted })
        assertEquals(1,flags.count { it.hasScreeningFlag })
        assertEquals(1,flags.count { it.confirmed })
        assertTrue(flags.last().confirmed && flags.last().hasScreeningFlag)
        assertFalse(archivePopulationFlags(row("false positive",TfopwgDisposition.FP,0.4)).hasScreeningFlag)
        assertFalse(archivePopulationFlags(row("nonfinite",TfopwgDisposition.PC,Double.NaN)).hasScreeningFlag)
    }

    @Test fun similarityUsesOnlyExplicitInputsAndProvenance() {
        val c = row("Physical input fixture",TfopwgDisposition.CP)
        assertEquals(1.0,archiveRadiusTemperatureSimilarity(c.copy(
            planetRadiusEarth=1.0,equilibriumTempK=255.0))!!.toDouble(),1e-8)
        assertNull(archiveRadiusTemperatureSimilarity(c.copy(planetRadiusEarth=null)))
        assertNull(archiveRadiusTemperatureSimilarity(c.copy(equilibriumTempK=Double.NaN)))
        assertNull(archiveRadiusTemperatureSimilarity(c.copy(radiusProvenance="ESTIMATED_MR_RELATION")))
        assertNull(archiveRadiusTemperatureSimilarity(c.copy(radiusProvenance="DERIVED_FROM_CATALOG_DEPTH")))
        assertNull(archiveRadiusTemperatureSimilarity(c.copy(disposition=TfopwgDisposition.FA)))
        assertNotEquals(c.earthSimilarityIndex,archiveRadiusTemperatureSimilarity(c))
    }

    @Test fun habitableZoneFluxScreenIsModelSpecificAndOptional() {
        val c = row("Flux fixture",TfopwgDisposition.CP)
        assertFalse(archivePopulationFlags(c.copy(isInHabitableZone=true)).inHabitableZone)
        val good = c.copy(insolationEarthFlux=1.0,stellarEffTempK=5772.0)
        assertTrue(archivePopulationFlags(good).inHabitableZone)
        assertFalse(archivePopulationFlags(good,applySingleStarHabitableZone=false).inHabitableZone)
    }
}
