package com.synthesis

import com.synthesis.data.service.ai.AstrophysicsAiService
import org.junit.Assert.*
import org.junit.Test

class CandidateRecommendationIntegrityTest {
    @Test fun acceptsKnownRecommendations() {
        val result = AstrophysicsAiService.validatedCandidateRecommendations("CHECK_EPHEMERIS\nCHECK_JWST_ETC")
        assertNotNull(result)
        assertEquals(2, result!!.size)
        assertTrue(result[1].contains("ETC"))
    }

    @Test fun rejectsInventedScientificClaims() {
        listOf(
            "Planet confirmed at 130 sigma",
            "CHECK_SECONDARY\nEclipse confirmed at 69 ppm",
            "CHECK_JWST_ETC\nSNR=10",
            "CHECK_EPHEMERIS\nCHECK_EPHEMERIS",
            "CHECK_UNKNOWN",
            "",
            "```\nCHECK_EPHEMERIS\n```"
        ).forEach { assertNull(AstrophysicsAiService.validatedCandidateRecommendations(it)) }
    }
}
