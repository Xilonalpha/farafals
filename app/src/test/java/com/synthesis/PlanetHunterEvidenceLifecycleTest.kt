package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.service.worker.PlanetHunterEvidenceExport as Export
import com.synthesis.service.worker.PlanetHunterRunResume as Resume
import org.junit.Assert.*
import org.junit.Test

class PlanetHunterEvidenceLifecycleTest {
    private val hash="a".repeat(64)
    private val hashB="b".repeat(64)
    private fun snapshot(review:String?=null,run:String?=null) =
        Export.Snapshot(review,run,"SOUTH_97_98","status cu virgulă, ghilimele \"ok\"",2,if(review==null) 0 else 1,123)
    // Synthetic serialization fixtures, not observational receipts. The declared
    // filenames encode the same TIC and sectors as the historical review.
    private fun productName(tic: Long, sector: Int) =
        "tess2018206045859-s%04d-%016d-0100-s_lc.fits".format(java.util.Locale.ROOT, sector, tic)
    private val fileA=productName(42,1)
    private val fileB=productName(42,2)
    private val candidate="""{"review":"LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET","tic":42,
        "shaA":"$hash","shaB":"$hashB","period":2.5,"epoch":1600,"duration":2,"fileA":"$fileA","fileB":"$fileB","depth":1234.5,
        "B_covered":4,"B_supported":4,"roster":{"archivesSha":"candidate-index","pair":"SOUTH_1_2"}}""".trimIndent()

    @Test fun noResultExportsOnlyProvenanceAndExplicitUnavailableUncertainties() {
        val frozen=snapshot(run="""{"archivesSha":"last-index","lastTic":37}""")
        val json=JsonParser.parseString(Export.json(frozen)).asJsonObject
        assertEquals("NO_REVIEW_AVAILABLE",json["status"].asString)
        assertTrue(json["candidate"].isJsonNull)
        assertTrue(json["period_uncertainty_days"].isJsonNull)
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",json["fap_status"].asString)
        assertEquals("last-index",json["last_run_receipt"].asJsonObject["archivesSha"].asString)
        assertTrue(Export.csv(frozen).contains("ghilimele \"\"ok\"\""))
        assertTrue(Export.csv(frozen).contains("\"last-index\""))
    }
    @Test fun candidateSourceRemainsFrozenWhenNewRollupIsDifferent() {
        val frozen=snapshot(candidate,"""{"archivesSha":"new-index"}""")
        val json=JsonParser.parseString(Export.json(frozen)).asJsonObject
        assertEquals("candidate-index",json["candidate"].asJsonObject["roster"].asJsonObject["archivesSha"].asString)
        assertEquals("new-index",json["last_run_receipt"].asJsonObject["archivesSha"].asString)
        assertEquals("SINTESYS-Hunter-TIC-42.csv",Export.filename(frozen,"csv"))
        val csv=Export.csv(frozen)
        assertTrue(csv.contains("\"candidate-index\"")); assertFalse(csv.contains("new-index"))
        assertTrue(csv.contains("\"1234.5\"")); assertTrue(csv.contains("\"$fileB\""))
        assertTrue(Export.json(snapshot(candidate.replace(hash,"???"))).contains("NO_REVIEW_AVAILABLE"))
    }
    @Test fun completeExportsCombineArchiveAndLegacyWithoutCollapsingSignals() {
        val older = candidate.replace("1234.5", "104.5")
        val thirdFileB = productName(170,2)
        val third = candidate.replace("\"tic\":42", "\"tic\":170")
            .replace(fileA,productName(170,1)).replace(fileB,thirdFileB)
        val invalid = candidate.replace(hash, "bad")
        val s = snapshot(candidate).copy(allStoredSignals = mapOf(
            ("signal_archive_" + java.security.MessageDigest.getInstance("SHA-256")
                .digest(older.toByteArray()).joinToString("") { "%02x".format(it) }) to older,
            "signal_reviews_42" to "[$older,$candidate]",
            "review_170" to third,
            "review_999" to invalid,
            "active_credential" to "never export this",
        ))
        val json = JsonParser.parseString(Export.json(s)).asJsonObject
        assertEquals(3, json["exported_signal_count"].asInt)
        val rows = json["signal_history"].asJsonArray
        assertEquals(listOf(42L,42L,170L), rows.map { it.asJsonObject["tic"].asLong }.sorted())
        val csv = Export.csv(s)
        val lines = csv.lineSequence().filter { it.isNotBlank() }.toList()
        assertEquals(5, lines.size)
        assertTrue(lines.last().startsWith("\"RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT\""))
        assertEquals(1, json["rejected_legacy_storage_key_count"].asInt)
        assertTrue(csv.contains("full_signal_record_json"))
        assertTrue(csv.contains("104.5") && csv.contains(thirdFileB) && csv.contains("candidate-index"))
        assertFalse(csv.contains("never export this"))
        assertFalse(Export.json(s).contains("never export this"))
    }

    @Test fun malformedStoredKeysAreReportedSeparatelyInBothFormats() {
        val wrongIndependentEvidence = candidate.replace(hashB, hash)
        val s = snapshot(wrongIndependentEvidence).copy(allStoredSignals = mapOf(
            "signal_archive_${"0".repeat(64)}" to candidate,
            "signal_reviews_42" to "[$candidate,$wrongIndependentEvidence]",
            "review_51" to 123,
            "mono_screen_${"0".repeat(64)}" to "{",
        ))
        val json = JsonParser.parseString(Export.json(s)).asJsonObject
        assertTrue(json["candidate"].isJsonNull)
        assertEquals(1, json["exported_signal_count"].asInt)
        assertEquals(1, json["rejected_archive_receipt_count"].asInt)
        assertEquals(2, json["rejected_legacy_storage_key_count"].asInt)
        assertEquals(1, json["rejected_mono_storage_key_count"].asInt)
        val diagnostic = Export.csv(s).lineSequence().single { it.contains("RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT") }
        val header = Export.csv(s).lineSequence().first().split(',').map { it.trim('"') }
        // Diagnostic row contains only empty fields, counts and fixed scope labels;
        // the embedded candidate JSON and other comma-bearing fields are absent.
        val diagnosticFields = diagnostic.split(',').map { it.trim('"') }
        assertEquals(header.size, diagnosticFields.size)
        fun diagnosticCount(name: String) = diagnosticFields[header.indexOf(name)]
        assertEquals("1",diagnosticCount("rejected_archive_receipt_count"))
        assertEquals("2",diagnosticCount("rejected_legacy_storage_key_count"))
        assertEquals("1",diagnosticCount("rejected_mono_storage_key_count"))
        assertEquals("1",diagnosticCount("rejected_selected_review_count"))
        assertEquals("0",diagnosticCount("retained_legacy_quarantine_key_count"))
    }

    @Test fun malformedOrCrossTargetLegacyFilenameCannotBecomeTrustedExport() {
        for (invalid in listOf(candidate.replace(fileA,"first.fits"),
            candidate.replace(fileB,productName(170,2)),
            candidate.replace(fileB,productName(42,1)))) {
            val s = snapshot(invalid).copy(allStoredSignals=mapOf("review_42" to invalid))
            val json = JsonParser.parseString(Export.json(s)).asJsonObject
            assertTrue(json["candidate"].isJsonNull)
            assertEquals(0,json["exported_signal_count"].asInt)
            assertEquals(1,json["rejected_selected_review_count"].asInt)
            assertEquals(1,json["rejected_legacy_storage_key_count"].asInt)
            assertEquals(invalid,s.allStoredSignals["review_42"])
            assertTrue(Export.csv(s).contains("RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT"))
        }
    }

    @Test fun exportsHoldoutGridSensitivityWithoutImplyingCovariance() {
        val raw = JsonParser.parseString(candidate).asJsonObject.apply {
            addProperty("holdoutEpochAnchoredGridHalfStepDriftMinutes", 12.5)
            addProperty("holdoutDriftScope", "GRID_ONLY_NOT_EPHEMERIS_UNCERTAINTY")
            addProperty("holdoutEphemerisCovarianceStatus", "NOT_ESTIMATED")
        }.toString()
        val csv = Export.csv(snapshot(raw))
        assertTrue(csv.contains("\"holdoutEpochAnchoredGridHalfStepDriftMinutes\",\"holdoutDriftScope\",\"holdoutEphemerisCovarianceStatus\""))
        assertTrue(csv.contains("\"12.5\",\"GRID_ONLY_NOT_EPHEMERIS_UNCERTAINTY\",\"NOT_ESTIMATED\""))
        val json = JsonParser.parseString(Export.json(snapshot(raw))).asJsonObject
        assertTrue(json["epoch_uncertainty_btjd_days"].isJsonNull)
        assertEquals(12.5, json["candidate"].asJsonObject["holdoutEpochAnchoredGridHalfStepDriftMinutes"].asDouble, 0.0)
    }

    @Test fun excludedCoverageIsExportedAsScopeNotCandidate() {
        val s = snapshot(candidate, """{"ebWithheld":{"scope":"NOT_SEARCHED_BY_EB_POLICY","ticIds":[260128333]},
            "scopeNotEvaluated":{"scope":"RESIDUAL_NOT_SEARCHED","remainingA":259}}""")
        val json = JsonParser.parseString(Export.json(s)).asJsonObject
        assertEquals(1, json["exported_signal_count"].asInt)
        assertEquals(260128333, json["last_run_receipt"].asJsonObject["ebWithheld"].asJsonObject["ticIds"].asJsonArray[0].asInt)
        val lines = Export.csv(s).lineSequence().filter { it.isNotBlank() }.toList()
        assertEquals(3, lines.size)
        assertFalse(lines[1].contains("260128333"))
        assertTrue(lines[2].contains("RUN_SCOPE_NOT_CANDIDATE") && lines[2].contains("260128333"))
        assertTrue(lines[2].contains("RESIDUAL_NOT_SEARCHED"))
    }

    @Test fun resumeRejectsStaleTokenAndWrongCampaignOrPair() {
        val active = Resume.Scope("active", "SOUTH_1_2", "INDEX_ROSTER")
        assertTrue(Resume.accepts(active, "active", "SOUTH_1_2", "INDEX_ROSTER", false))
        assertTrue(Resume.accepts(active, "active", "SOUTH_1_2", null, true))
        assertFalse(Resume.accepts(active, "active", "SOUTH_1_2", null, false))
        assertFalse(Resume.accepts(active, "stale", "SOUTH_1_2", "INDEX_ROSTER", true))
        assertFalse(Resume.accepts(active, "active", "SOUTH_97_98", "INDEX_ROSTER", true))
        assertFalse(Resume.accepts(active, "active", "SOUTH_1_2", "SINGLE_DIP_REVIEW", true))
        assertFalse(Resume.accepts(null, "active", "SOUTH_1_2", "INDEX_ROSTER", true))
    }
}
