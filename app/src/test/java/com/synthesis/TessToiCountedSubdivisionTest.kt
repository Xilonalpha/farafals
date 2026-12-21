package com.synthesis

import com.synthesis.data.repository.exoplanet.ToiInterval
import com.synthesis.data.repository.exoplanet.nextCountedToiInterval
import com.synthesis.data.repository.exoplanet.toiSurveyBoundedQuery
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class TessToiCountedSubdivisionTest {
    @Test fun eachInvocationCanResumeFromLastCountedBoundary() = runBlocking {
        val known = listOf("119.01", "727.02", "772.03", "913.02", "1027.03", "7926.01")
        var lower = 119_010L
        val upper = 7_926_011L
        var remaining = known.size.toLong()
        val seen = mutableListOf<String>()
        while (remaining > 0) {
            val (leaf, expected) = nextCountedToiInterval(ToiInterval(lower, upper), remaining, 2) { candidate ->
                known.count(candidate::contains).toLong()
            }
            val rows = known.filter(leaf::contains)
            assertEquals(expected, rows.size.toLong())
            assertTrue(expected in 1..2)
            assertTrue(leaf.start >= lower)
            lower = leaf.endExclusive // This is the only axis stored between invocations.
            remaining -= expected
            seen += rows
        }
        assertEquals(known, seen)
    }

    @Test fun impossibleCountAndIndivisibleRangeFailClosed() = runBlocking {
        assertTrue(runCatching {
            nextCountedToiInterval(ToiInterval(1000, 1002), 3, 2) { 4 }
        }.isFailure)
        assertTrue(runCatching {
            nextCountedToiInterval(ToiInterval(1000, 1001), 3, 2) { 3 }
        }.isFailure)
    }

    @Test fun boundedPageRemovesTopAndUsesHalfOpenInterval() {
        val sql = toiSurveyBoundedQuery(TessSurveyCriteria(scanBatchSize = 2), ToiInterval(727_020, 772_031))
        assertFalse(sql.contains("select top"))
        assertTrue(sql.contains("cast(toi as float) >= 727.020"))
        assertTrue(sql.contains("cast(toi as float) < 772.031"))
        assertTrue(sql.endsWith("order by cast(toi as float) asc, toi asc"))
    }
}
