package com.synthesis.data.repository.exoplanet

import org.junit.Assert.*
import org.junit.Test

class SpectralBibliographyTest {
    @Test
    fun prismBibliographyAndG395hObservationUseDistinctCorrectDois() {
        val registry = PublicSpectralDatasetRegistry()
        val prism = checkNotNull(registry.findBenchmarkByTargetName("WASP-39 b"))
        assertTrue(prism.facilityOrPaper.contains("Rustamkulov"))
        assertEquals("10.1038/s41586-022-05677-y", prism.publicationDoi)
        assertEquals("10.1038/s41586-022-05591-3", PublishedWasp39Transmission.doi)
        assertEquals("2023Natur.614..664A", PublishedWasp39Transmission.sourceBibcode)
        assertNotEquals(prism.publicationDoi, PublishedWasp39Transmission.doi)
    }

    @Test
    fun bibliographyListNeverProvidesUnverifiedBins() {
        val rows = PublicSpectralDatasetRegistry().getAllBenchmarks()
        assertEquals(4, rows.size)
        assertTrue(rows.all { !it.primaryTableVerified && it.spectrumPoints.isEmpty() })
    }
}
