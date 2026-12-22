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
}
