package com.synthesis.service.worker
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class HunterTargetOutcomeReceiptTest {
    private fun record(event:String,precommit:String?=null,science:String?=null,cursor:String?=null,
                       candidates:Int?=null,saved:Int?=null,alerts:Int?=null,pending:JSONObject?=null)=
        HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject().put("source_git_state","UNKNOWN"),
            JSONObject().put("discoveryFiles",JSONArray(listOf("test.fits"))),JSONArray(),
            listOf(JSONObject().put("band","STANDARD").put("pass",1).put("requestedGridPoints",10)
                .put("completedGridPoints",10).put("executed",true).put("largeDiagnostic",JSONArray(listOf(1,2,3)))),
            pending,event,science,cursor,candidates,saved,alerts,null,precommitSha=precommit)
    @Test fun noSignalIsNotCalibratedNegative() {
        val x=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|A_BELOW_THRESHOLD",cursor="hunter1|A_BELOW_THRESHOLD",candidates=0,saved=0,alerts=0)
        assertEquals(0,x.getInt("workerCandidateCountBeforeHistory"))
        assertEquals("UNRESOLVED_NOT_FULL_WORKER",x.getString("calibrationEndpointStatus"))
        assertEquals("NOT_PERFORMED",x.getString("nullAdjudication"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("fapStatus"))
        assertFalse(x.getJSONArray("completedGrids").getJSONObject(0).has("largeDiagnostic"))
    }
    @Test fun dedupNotificationAndCommitRemainSeparate() {
        val p=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|REVIEW_SAVED",cursor="hunter1|DUPLICATE_REVIEW",candidates=1,saved=0,alerts=0)
        assertTrue(p.isNull("relatedPrecommitSha256"))
        val c=record("CURSOR_COMMITTED","a".repeat(64),"hunter1|REVIEW_SAVED","hunter1|DUPLICATE_REVIEW",1,0,0)
        assertEquals("a".repeat(64),c.getString("relatedPrecommitSha256"))
        assertEquals("hunter1|REVIEW_SAVED",c.getString("workerScientificDecision"))
        assertEquals("hunter1|DUPLICATE_REVIEW",c.getString("cursorDisposition"))
        assertEquals("NOT_ASSERTED",c.getString("notificationDelivery"))
        assertThrows(IllegalArgumentException::class.java){record("CURSOR_COMMITTED")}
        assertThrows(IllegalArgumentException::class.java){record("WORKER_RETURNED_PRECOMMIT",candidates=1,saved=2)}
    }
    @Test fun pendingUnknownsRemainNullAndGridIncomplete() {
        val x=record("UNRESOLVED_PENDING_GRID",pending=JSONObject().put("requestedGridPoints",10)
            .put("completedGridPoints",4).put("executed",false).put("reason","BUDGET"))
        assertTrue(x.isNull("workerCandidateCountBeforeHistory"))
        assertTrue(x.isNull("workerScientificDecision"))
        assertEquals(4,x.getJSONObject("pendingGrid").getInt("completedGridPoints"))
        assertFalse(x.getJSONObject("pendingGrid").getBoolean("executed"))
    }
    @Test fun receiptReaderChecksDigestAndPreservesCorruptBytes() {
        val root=kotlin.io.path.createTempDirectory("outcomes-test").toFile()
        try {
            val payload=record("WORKER_RETURNED_PRECOMMIT").toString().toByteArray(Charsets.UTF_8)
            val h=java.security.MessageDigest.getInstance("SHA-256").digest(payload).joinToString(""){"%02x".format(it)}
            val shard=java.io.File(root,h.take(2)).apply{mkdirs()}
            java.io.File(shard,"$h.json").writeBytes(payload)
            java.io.File(shard,h.take(2)+"0".repeat(62)+".json").writeText("corrupted")
            val output=mutableListOf<String>()
            val r=HunterTargetOutcomeReceipt.forEachVerified(root){hash,raw->output+=raw;hash==h}
            assertEquals(1L,r.verified);assertEquals(1L,r.rejected)
            assertEquals(1,output.size)
            assertEquals("SINTESYS_HUNTER_TARGET_OUTCOME_V1",JSONObject(output[0]).getString("schema"))
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.forEachVerified(root){_,_->throw java.io.IOException("writer failed")}
            }
        }finally{root.deleteRecursively()}
    }
}
