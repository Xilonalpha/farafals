package com.synthesis.service.worker
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class HunterTargetOutcomeJsonExportTest {
    @Test fun exportedRawReceiptHashAndCorruptOversizedAccounting() {
        val root=kotlin.io.path.createTempDirectory("outcome-export-test").toFile()
        try {
            val row=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),
                JSONObject(),JSONArray(),emptyList(),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
            val payload=row.toString().toByteArray(Charsets.UTF_8)
            val h=HunterSignalHistory.persistUnpromoted(root,payload)
            val corrupt=java.io.File(root,"00").apply{mkdirs()}
            java.io.File(corrupt,"0".repeat(64)+".json").writeText("corrupted")
            java.io.RandomAccessFile(java.io.File(corrupt,"00"+"1".repeat(62)+".json"),"rw").use{
                it.setLength(8L*1024*1024+1)
            }
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,out["target_outcome_receipt_count"].asLong)
            assertEquals(1L,out["target_outcome_rejected_count"].asLong)
            assertEquals(1L,out["target_outcome_oversized_count"].asLong)
            assertTrue(out["target_outcome_directory_present"].asBoolean)
            val v=out.getAsJsonArray("target_outcome_receipts")[0].asJsonObject
            assertEquals(h,v["verified_target_outcome_sha256"].asString)
            assertEquals(row.toString(),v["raw_receipt_json"].asString)
            assertEquals(h,HunterResumableTransport.sha(v["raw_receipt_json"].asString.toByteArray(Charsets.UTF_8)))
            assertFalse(v["fits_bytes_rechecked_on_export"].asBoolean)
            assertEquals("NOT_PERFORMED",v["receipt"].asJsonObject["nullAdjudication"].asString)
            assertEquals("UNRESOLVED_NOT_FULL_WORKER",v["receipt"].asJsonObject["calibrationEndpointStatus"].asString)
        }finally{root.deleteRecursively()}
    }
    @Test fun allHistoricalRejectedSignalsExportWithExactHashesAndNoInventedFap() {
        val root=kotlin.io.path.createTempDirectory("unpromoted-export-test").toFile()
        try {
            // Explicit synthetic test records: verify archival semantics, not astronomy.
            fun review(tic:Long, reason:String) = JSONObject()
                .put("schema","SINTESYS_HUNTER_UNPROMOTED_V1").put("tic",tic)
                .put("campaign","NO_RECORDED_EVENTS")
                .put("diagnostic",JSONObject().put("reason",reason))
            val old=review(123,"DISCOVERY_GATE")
            val recent=review(456,"MATCHES_PREVIOUS_MASK").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            val originals=listOf(old,recent).associate { r->
                val text=r.toString()
                HunterSignalHistory.persistUnpromoted(root,text.toByteArray(Charsets.UTF_8)) to text
            }
            HunterSignalHistory.persistUnpromoted(root,review(777,"ARTIFICIAL").put("fapStatus",0.001)
                .toString().toByteArray(Charsets.UTF_8))
            val badShard=java.io.File(root,"00").apply{mkdirs()}
            java.io.File(badShard,"0".repeat(64)+".json").writeText("corrupted")
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",2,0,1,unpromotedDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(2L,out["unpromoted_signal_receipt_count"].asLong)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["fap_status"].asString)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["fpp_status"].asString)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["nfpp_status"].asString)
            assertEquals(3,out["probability_semantics"].asJsonObject.size())
            assertEquals(2L,out["unpromoted_signal_rejected_count"].asLong)
            assertEquals(0,out["exported_signal_count"].asInt)
            val rows=out.getAsJsonArray("unpromoted_signal_receipts")
            val got=rows.associate{e->
                val r=e.asJsonObject
                assertFalse(r["fits_bytes_rechecked_on_export"].asBoolean)
                assertEquals("UNPROMOTED_SIGNAL_REVIEW_NOT_A_CONFIRMED_PLANET",r["export_classification"].asString)
                val raw=r["raw_receipt_json"].asString
                val hash=r["verified_unpromoted_receipt_sha256"].asString
                assertEquals(hash,HunterResumableTransport.sha(raw.toByteArray(Charsets.UTF_8)))
                hash to raw
            }
            assertEquals(originals,got)
            val csv=PlanetHunterEvidenceExport.csv(snap)
            for(h in originals.keys) assertTrue(csv.contains(h))
            assertTrue(csv.contains("MATCHES_PREVIOUS_MASK"))
            assertTrue(csv.contains("DISCOVERY_GATE"))
            assertFalse(csv.contains("ARTIFICIAL"))
            assertTrue(csv.contains("unpromoted_signal_record_json"))
            assertTrue(csv.contains("UNAVAILABLE_NOT_ESTIMATED"))
            assertTrue(java.io.File(badShard,"0".repeat(64)+".json").exists())
        }finally{root.deleteRecursively()}
    }
}
