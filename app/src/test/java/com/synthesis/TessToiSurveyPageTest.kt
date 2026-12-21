package com.synthesis

import com.synthesis.data.repository.exoplanet.nextToiSurveyCursor
import com.synthesis.data.repository.exoplanet.toiSurveyCoverageKey
import com.synthesis.data.repository.exoplanet.toiSurveyPageQuery
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import org.junit.Assert.*
import org.junit.Test

class TessToiSurveyPageTest {
    @Test fun archiveTextKeysUseNumericOrderAndRetainSuffix() {
        val cursor = nextToiSurveyCursor(null, listOf("1001.01", "1027.10"))
        assertEquals("1027.10", cursor)
        val query = toiSurveyPageQuery(TessSurveyCriteria(scanBatchSize = 2), cursor)
        assertTrue(query.contains("toi as archive_toi_key"))
        assertTrue(query.contains("cast(toi as float) > 1027.10 OR (cast(toi as float) = 1027.10 AND toi > '1027.10')"))
        assertTrue(query.endsWith("order by cast(toi as float) asc, toi asc"))
        assertEquals("1200.01", nextToiSurveyCursor(cursor, listOf("1100.01", "1200.01")))
        assertNull(nextToiSurveyCursor("1200.01", emptyList()))
        assertEquals("1027.100", nextToiSurveyCursor("1027.10", listOf("1027.100")))
        assertThrows(IllegalStateException::class.java) {
            nextToiSurveyCursor("1027.100", listOf("1027.10"))
        }
    }

    @Test fun staleOutOfOrderOrMissingKeysCannotAdvance() {
        assertThrows(IllegalStateException::class.java) {
            nextToiSurveyCursor("1027.10", listOf("1027.10", "1100.01"))
        }
        assertThrows(IllegalStateException::class.java) {
            nextToiSurveyCursor(null, listOf("1234.01", "742.01"))
        }
        assertThrows(IllegalStateException::class.java) { nextToiSurveyCursor(null, listOf(null)) }
        assertThrows(IllegalArgumentException::class.java) {
            toiSurveyPageQuery(TessSurveyCriteria(), "1027.01'")
        }
    }

    @Test fun onlyScientificCriteriaChangesInvalidateCheckpoint() {
        val criteria = TessSurveyCriteria()
        assertEquals(toiSurveyCoverageKey(criteria), toiSurveyCoverageKey(criteria.copy(scanBatchSize = 140)))
        assertNotEquals(toiSurveyCoverageKey(criteria), toiSurveyCoverageKey(criteria.copy(minSnr = 8.0)))
        assertNotEquals(toiSurveyCoverageKey(criteria), toiSurveyCoverageKey(criteria.copy(dwarfStarsOnly = false)))
    }
}
