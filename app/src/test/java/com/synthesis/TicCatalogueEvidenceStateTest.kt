package com.synthesis

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.synthesis.domain.model.xilon.Tic141913165ReportData
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class TicCatalogueEvidenceStateTest {
    private val now = Instant.parse("2026-12-21T20:00:00Z")
    private val base = Tic141913165ReportData.DEFAULT

    @Test fun failedRefreshDoesNotPresentHistoricMatchesAsCurrent() {
        val live = base.withLiveArchiveVerification(true, false, "2026-12-21T19:00:00Z", now = now)
        assertEquals(true, live.vettingAndArchivalCrossMatch.nasaToiMatch)
        assertEquals("UNKNOWN", live.vettingAndArchivalCrossMatch.snapshotDateIso)
        assertEquals("2026-12-21T19:00:00Z", live.vettingAndArchivalCrossMatch.liveVerifiedAtIso)
        val renewed = live.withLiveArchiveVerification(null, false, "2026-12-21T19:30:00Z", now = now)
        val v = renewed.vettingAndArchivalCrossMatch
        assertNull(v.nasaToiMatch)
        assertNull(v.nasaPscompparsMatch)
        assertNull(v.liveVerifiedAtIso)
        assertEquals(true, v.lastSuccessfulQuery?.nasaToiMatch)
        assertTrue(v.requiresLiveVerification)
        assertEquals("ARCHIVE_STATUS_UNVERIFIED", renewed.targetIdentifiers.status)
    }

    @Test fun futureTimeAndBlankProvenanceCannotAuthorizeAbsence() {
        assertTrue(base.withLiveArchiveVerification(false, false, "2026-12-21T20:00:01Z", now = now)
            .vettingAndArchivalCrossMatch.requiresLiveVerification)
        assertTrue(base.withLiveArchiveVerification(false, false, now.toString(), " ", now)
            .vettingAndArchivalCrossMatch.requiresLiveVerification)
        assertEquals(false, base.withLiveArchiveVerification(false, false, now.toString(), now = now)
            .vettingAndArchivalCrossMatch.nasaToiMatch)
    }

    @Test fun jsonRejectsNonphysicalFieldsAndDoesNotRestoreLiveAuthority() {
        val live = base.withLiveArchiveVerification(true, true, now.toString(), now = now)
        val restored = Tic141913165ReportData.fromJson(Gson().toJson(live))
        assertTrue(restored.vettingAndArchivalCrossMatch.requiresLiveVerification)
        assertNull(restored.vettingAndArchivalCrossMatch.nasaPscompparsMatch)
        assertNull(restored.vettingAndArchivalCrossMatch.lastSuccessfulQuery)
        val invalid = JsonParser.parseString(Tic141913165ReportData.RAW_JSON_REPORT).asJsonObject
        invalid.getAsJsonObject("targetIdentifiers").addProperty("raDeg", 360.0)
        assertNull(Tic141913165ReportData.fromJsonOrNull(invalid.toString()))
        val missing = JsonParser.parseString(Tic141913165ReportData.RAW_JSON_REPORT).asJsonObject
        missing.getAsJsonObject("hostStellarProperties").remove("starMassSolar")
        assertNull(Tic141913165ReportData.fromJsonOrNull(missing.toString()))
        assertTrue(JsonParser.parseString(Tic141913165ReportData.RAW_JSON_REPORT).asJsonObject
            .getAsJsonObject("vettingAndArchivalCrossMatch")["nasaToiMatch"].isJsonNull)
    }
}
