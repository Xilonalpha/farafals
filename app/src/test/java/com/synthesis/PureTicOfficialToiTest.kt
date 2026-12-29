package com.synthesis

import com.synthesis.data.repository.xilon.resolvedOfficialToiId
import com.synthesis.domain.model.xilon.PureTicCandidate
import org.junit.Assert.*
import org.junit.Test

class PureTicOfficialToiTest {
    private val source = "NASA Exoplanet Archive TAP Live (toi table)"
    private val seed = PureTicCandidate("142087638", "custom", "unverified", discoveryOrigin = source)

    @Test fun keepsAllCandidatesOfOneHostDistinct() {
        assertEquals("2404.01", resolvedOfficialToiId(seed.copy(candidateKey = "142087638_TOI_2404.01")))
        assertEquals("2404.02", resolvedOfficialToiId(seed.copy(candidateKey = "142087638_TOI_2404.02")))
        assertEquals("2404.03", resolvedOfficialToiId(seed.copy(candidateKey = "142087638_TOI_2404.03")))
        assertEquals("2404.10", resolvedOfficialToiId(seed.copy(candidateKey = "142087638_TOI_2404.1")))
    }

    @Test fun rejectsLabelsWithoutProviderProofAndMismatchedHostKeys() {
        assertNull(resolvedOfficialToiId(seed.copy(candidateKey = "110996418_TOI_5171.01")))
        assertNull(resolvedOfficialToiId(seed.copy(name = "TOI-2404.01")))
        assertNull(resolvedOfficialToiId(seed.copy(discoveryOrigin = "unverified", candidateKey = "142087638_TOI_2404.01")))
        assertEquals("2404.01", resolvedOfficialToiId(seed.copy(officialToiId = "2404.01")))
    }
}
