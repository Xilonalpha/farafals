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
    /** Parse one CSV record, preserving escaped quotes. The synthetic and
     * historical compact JSON records below have no literal newlines. */
    private fun parseCsvLine(line:String):List<String> {
        val cells=mutableListOf<String>();val value=StringBuilder();var quoted=false;var i=0
        while(i<line.length) { val c=line[i]
            when {
                c=='"' && quoted && i+1<line.length && line[i+1]=='"' -> {value.append('"');i++}
                c=='"' -> quoted=!quoted
                c==',' && !quoted -> {cells.add(value.toString());value.setLength(0)}
                else -> value.append(c)
            };i++
        }
        assertFalse(quoted);cells.add(value.toString());return cells
    }
    @Test fun completeAndPendingOutcomeScoresExportLosslesslyInJsonAndCsv() {
        val root=kotlin.io.path.createTempDirectory("target-outcome-score-export").toFile()
        try {
            val grid=HunterTargetOutcomeReceipt.withCompletedBlsScore(JSONObject().put("band","STANDARD")
                .put("requestedGridPoints",8).put("completedGridPoints",8).put("remainingGridPoints",0)
                .put("executed",true),ByteArray(32){7},3.2,0.0001,"WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",2200)
            val row=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),JSONObject(),JSONArray(),
                listOf(grid),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
            val old=JSONObject(row.toString()).apply{remove("fppStatus");remove("nfppStatus");remove("observedBlsGridScoreEvidence")}
            val falseFamily=JSONObject(row.toString()).apply {
                getJSONObject("observedBlsGridScoreEvidence").put("completeSearchFamilyMaximum",3.2)
            }
            val falseFpp=JSONObject(row.toString()).put("fppStatus",0.001)
            fun save(x:JSONObject)=HunterSignalHistory.persistUnpromoted(root,x.toString().toByteArray(Charsets.UTF_8))
            val originals=listOf(row,old).associate { save(it) to it.toString() }
            val rejected=listOf(save(falseFamily),save(falseFpp))
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val json=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(2L,json["target_outcome_receipt_count"].asLong)
            assertEquals(2L,json["target_outcome_rejected_count"].asLong)
            val j=json.getAsJsonArray("target_outcome_receipts").associate { e ->
                val v=e.asJsonObject;v["verified_target_outcome_sha256"].asString to v["raw_receipt_json"].asString }
            assertEquals(originals,j)
            val lines=PlanetHunterEvidenceExport.csv(snap).trimEnd().split("\r\n").map(::parseCsvLine)
            val header=lines.first();assertTrue(lines.all { it.size==header.size })
            val records=lines.drop(1).map { header.zip(it).toMap() }
            val restored=records.filter { it["source_scope"]=="verified_target_outcome_receipt" }.associate {
                val hash=it.getValue("verified_target_outcome_sha256");val raw=it.getValue("target_outcome_record_json")
                assertEquals(hash,HunterResumableTransport.sha(raw.toByteArray(Charsets.UTF_8)))
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["fap_status"])
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["fpp_status"])
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["nfpp_status"])
                hash to raw
            }
            assertEquals(originals,restored)
            val audit=records.single { it["evidence_status"]=="TARGET_OUTCOME_EXPORT_DIRECTORY_AUDIT" }
            assertEquals("2",audit["target_outcome_receipt_count"])
            assertEquals("2",audit["target_outcome_rejected_count"])
            for(h in rejected) assertTrue(java.io.File(java.io.File(root,h.take(2)),"$h.json").exists())
            assertFalse(PlanetHunterEvidenceExport.csv(snap).contains("0.001"))
        } finally {root.deleteRecursively()}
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
