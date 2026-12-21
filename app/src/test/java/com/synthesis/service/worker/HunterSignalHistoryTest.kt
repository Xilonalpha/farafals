package com.synthesis.service.worker

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterSignalHistoryTest {
    private val tic = 231717326L
    private fun row(period: Double, epoch: Double, category: HunterStatus.Kind, id: Long = tic) =
        JSONObject().put("tic", id).put("period", period).put("epoch", epoch).put("duration", 1.75)
            .put("startBtjd", 3041.1).put("endBtjd", 3150.1).put("catalogDisposition", category.name)

    @Test fun previousRedetectionDoesNotVetoDifferentSignalOnSameTic() {
        val known = row(2.3329365107184397, 3041.4553602443275, HunterStatus.Kind.TCE_REDETECTED)
        // Synthetic distinct-signal control, not an observed second transit candidate.
        val other = row(4.09, 3041.9, HunterStatus.Kind.CATALOGUED_HOST)
        val history = HunterSignalHistory.read(null, known.toString())
        assertFalse(HunterSignalHistory.alreadyReviewed(other, history))
        assertTrue(HunterExoMast.needsManualReview(HunterStatus.Kind.CATALOGUED_HOST))
        assertFalse(HunterExoMast.needsManualReview(HunterStatus.Kind.TCE_REDETECTED))
        val saved = HunterSignalHistory.read(HunterSignalHistory.prepend(other, history), null)
        assertEquals(2, saved.size)
        assertTrue(HunterSignalHistory.alreadyReviewed(known, saved))
        assertTrue(HunterSignalHistory.alreadyReviewed(other, saved))
    }

    @Test fun matchesSameSignalButNotAnotherPhaseOrAnotherTic() {
        val kind = HunterStatus.Kind.KNOWN_UNCONFIRMED
        val prev = row(2.3329, 3041.455, kind)
        val history = listOf(prev)
        assertTrue(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455 + 2.3329, kind), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3042.02, kind), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455, kind, tic + 1), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455, HunterStatus.Kind.TCE_REDETECTED), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(4.6658, 3041.455, kind), history))
        assertTrue(HunterExoMast.needsManualReview(kind))
        assertTrue(HunterExoMast.needsManualReview(HunterStatus.Kind.NO_CATALOG_MATCH))
    }

    @Test fun savesBoundedHistoryAndAcceptsMalformedLegacySafely() {
        val kind = HunterStatus.Kind.NO_CATALOG_MATCH
        assertTrue(HunterSignalHistory.read("broken", "broken").isEmpty())
        var history = emptyList<JSONObject>()
        repeat(15) { i ->
            history = HunterSignalHistory.read(HunterSignalHistory.prepend(row(2.5+i*0.1, 3041.6, kind), history), null)
        }
        assertEquals(12, history.size)
        assertEquals(3.9, history.first().getDouble("period"), 1e-12)
    }
}
