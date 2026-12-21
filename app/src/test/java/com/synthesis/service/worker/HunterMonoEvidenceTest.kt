package com.synthesis.service.worker

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class HunterMonoEvidenceTest {
    @Test fun aMonoScreenIsExportedWithoutBecomingAPlanetCandidate() {
        // Serialization control (no synthetic rows are used as observations).
        val fixture = """{"tic":110996418,"scope":"SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT",
            "candidateDips":[{"sector":46}],"periodDays":null}"""
        val data=PlanetHunterEvidenceExport.Snapshot(null,null,"SOUTH_97_98","",1,0,1,
            allStoredSignals=mapOf("mono_screen_"+"a".repeat(64) to fixture))
        val json=JsonParser.parseString(PlanetHunterEvidenceExport.json(data)).asJsonObject
        assertEquals("SINGLE_DIP_SCREEN_ONLY",json.get("status").asString)
        assertTrue(json.get("candidate").isJsonNull)
        assertEquals(0,json.getAsJsonArray("signal_history").size())
        assertEquals(1,json.getAsJsonArray("single_dip_screens").size())
        assertEquals("LEGACY_TIMING_RECORD_NO_STRUCTURED_PRODUCT_LINKAGE",
            json.getAsJsonArray("single_dip_screens")[0].asJsonObject.get("exported_product_linkage").asString)
        assertTrue(PlanetHunterEvidenceExport.csv(data).contains("LEGACY_TIMING_RECORD_NO_STRUCTURED_PRODUCT_LINKAGE"))
        assertTrue(PlanetHunterEvidenceExport.csv(data).contains("SINGLE_DIP_SCREEN_ONLY"))
        assertTrue(PlanetHunterEvidenceExport.csv(data).contains("single_dip_screen_json"))
    }
    @Test fun structuredMonoRoundTripsAndCrossProductForgeryIsCountedNotPublished() {
        val sha = "a".repeat(64)
        val file = "tess2022000000000-s0046-0000000110996418-0001-s_lc.fits"
        val url = com.synthesis.engine.xilon.HunterProduct(110996418, 46, file).url
        val fixture = """{"tic":110996418,"scope":"${HunterEvidenceIdentity.MONO}","periodDays":null,
            "timeReference":"BTJD_TDB","products":[{"sector":46,"filename":"$file","url":"$url","sha256":"$sha",
             "timeReference":"BTJD_TDB","cadenceSeconds":120,"fluxColumn":"PDCSAP_FLUX","qualityPolicy":"QUALITY_ZERO",
             "samplingPolicy":"NATIVE_TIMESTAMPS","rawCadences":100,"retainedCadences":90}],
            "candidateDips":[{"sector":46,"sha256":"$sha","filename":"$file","url":"$url","epochBtjd":2000.005,
             "measurement":{"beforeBtjd":1999.999,"firstBelowBtjd":2000,"lastBelowBtjd":2000.01,
             "afterBtjd":2000.011,"thresholdWidthLowerHours":0.24,"thresholdWidthUpperHours":0.288,
             "belowThresholdCadences":4,"distinctUsableCadences":70,"medianObservedCadenceSeconds":120,
             "baselineRobustScatterResidual":0.001,"baselineDetrendedResidual":0.0,"eventMedianDetrendedResidual":-0.01,
             "dipDepthPpm":10000,"firstHalfMedianRelativeDepthPpm":null,"secondHalfMedianRelativeDepthPpm":null,
             "physicalTransitDurationHours":null,"epochUncertaintyBtjdDays":null,"depthUncertaintyPpm":null}}]}"""
        val original = JsonParser.parseString(fixture).asJsonObject
        val wrong = original.deepCopy().apply {
            getAsJsonArray("candidateDips")[0].asJsonObject.addProperty("sha256", "b".repeat(64))
        }
        val s = PlanetHunterEvidenceExport.Snapshot(null, null, "", "", 0, 0, 1, allStoredSignals = mapOf(
            "mono_screen_${"1".repeat(64)}" to fixture,
            "mono_screen_${"2".repeat(64)}" to wrong.toString(),
        ))
        val json = JsonParser.parseString(PlanetHunterEvidenceExport.json(s)).asJsonObject
        assertEquals(1, json["rejected_mono_storage_key_count"].asInt)
        val mono = json.getAsJsonArray("single_dip_screens").single().asJsonObject
        assertEquals("MONO_DECLARED_PRODUCTS_BYTES_NOT_RECHECKED", mono.remove("exported_product_linkage").asString)
        assertEquals(original, mono)
        val csv = PlanetHunterEvidenceExport.csv(s)
        assertTrue(csv.contains("10000") && csv.contains(sha))
        assertFalse(csv.contains("b".repeat(64)))
        assertTrue(csv.contains("RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT"))
        assertTrue(json["candidate"].isJsonNull)
    }
}
