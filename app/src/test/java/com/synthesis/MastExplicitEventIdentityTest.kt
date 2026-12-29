package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.repository.xilon.*
import org.junit.Assert.*
import org.junit.Test

class MastExplicitEventIdentityTest {
    private val tic = "231717326"
    private val sector = "s0064-s0064"
    private fun officialHeader() = JsonParser.parseString(
        requireNotNull(javaClass.getResource("/hunter/tic231717326/s0064-s0064-tce1.json")).readText()
    ).asJsonObject.getAsJsonObject("DV Data Header")

    @Test fun archived2023TceRequiresExplicitIdentityEvenForOnePeriodOrNoPeriod() {
        val event = requireNotNull(verifiedMastEvent(tic, sector, "1", officialHeader()))
        assertEquals(2.3329365107184397, event.periodDays, 0.0)
        assertEquals(3041.4553602443275, event.epochBtjd, 0.0)
        assertEquals(listOf(event), orderMastArchiveChoices(listOf(event), null))
        assertEquals(listOf(event), orderMastArchiveChoices(listOf(event), event.periodDays))
        assertNull(selectedMastArchiveEvent(listOf(event), null))
        assertEquals(event, selectedMastArchiveEvent(listOf(event), event))
    }

    @Test fun samePeriodCannotSelectStaleEpochOrDifferentSignal() {
        val known = requireNotNull(verifiedMastEvent(tic, sector, "1", officialHeader()))
        // Synthetic metadata-only negative, not a second known astronomical event.
        val other = known.copy(tce = "2", epochBtjd = known.epochBtjd + known.periodDays / 2)
        assertNull(selectedMastArchiveEvent(listOf(known, other), null))
        assertNull(selectedMastArchiveEvent(listOf(known, other), known.copy(epochBtjd = other.epochBtjd)))
        assertNull(selectedMastArchiveEvent(listOf(known, other.copy(tce = known.tce)), known))
        assertEquals(other, selectedMastArchiveEvent(listOf(known, other), other))
    }

    @Test fun distinctArchiveDecimalsRemainDistinctWhenRoundedDoublesAgree() {
        val known = requireNotNull(verifiedMastEvent(tic, sector, "1", officialHeader()))
        val changed = officialHeader().also { it.addProperty("TEPOCH", "3041.45536024432750001") }
        val fresh = requireNotNull(verifiedMastEvent(tic, sector, "1", changed))
        assertEquals(known.epochBtjd, fresh.epochBtjd, 0.0)
        assertNull(selectedMastArchiveEvent(listOf(fresh), known))
    }

    @Test fun missingEpochAndUnverifiedTimeStandardAreNotCandidates() {
        assertNull(verifiedMastEvent(tic, sector, "1", officialHeader().also { it.remove("TEPOCH") }))
        assertNull(verifiedMastEvent(tic, sector, "1", officialHeader().also { it.addProperty("TIMESYS", "UTC") }))
        assertNull(verifiedMastEvent(tic, sector, "1", officialHeader().also { it.remove("TIMEREF") }))
        assertNull(verifiedMastEvent("999", sector, "1", officialHeader()))
        assertNull(verifiedMastEvent(tic, sector, "2", officialHeader()))
    }
}
