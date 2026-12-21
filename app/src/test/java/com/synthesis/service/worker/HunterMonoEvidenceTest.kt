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
}
