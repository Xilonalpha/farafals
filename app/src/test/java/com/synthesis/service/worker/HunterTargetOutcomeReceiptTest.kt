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
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("fppStatus"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("nfppStatus"))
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
    @Test fun exactCursorPrecommitRecoveryIsIdempotentAndDoesNotInventScience() {
        val root=kotlin.io.path.createTempDirectory("recover-target-outcome").toFile()
        try {
            val p=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|A_BELOW_THRESHOLD",
                cursor="hunter1|A_BELOW_THRESHOLD",candidates=0,saved=0,alerts=0)
            val payload=p.toString().toByteArray(Charsets.UTF_8)
            val hash=java.security.MessageDigest.getInstance("SHA-256").digest(payload).joinToString(""){"%02x".format(it)}
            val f=java.io.File(java.io.File(root,hash.take(2)).apply{mkdirs()},"$hash.json")
            f.writeBytes(payload)
            fun recover(tic:Long=123, digest:String="abc") = HunterTargetOutcomeReceipt.committedFromPrecommit(
                root,hash,tic,"CAMPAIGN","PAIR",digest)
            val a=recover()
            assertArrayEquals(a,recover())
            val terminal=JSONObject(a.toString(Charsets.UTF_8))
            assertEquals("CURSOR_COMMITTED",terminal.getString("event"))
            assertEquals(hash,terminal.getString("relatedPrecommitSha256"))
            assertEquals("hunter1|A_BELOW_THRESHOLD",terminal.getString("workerScientificDecision"))
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",terminal.getString("fapStatus"))
            assertEquals("NOT_ASSERTED",terminal.getString("notificationDelivery"))
            assertArrayEquals(payload,f.readBytes())
            assertThrows(java.io.IOException::class.java){recover(tic=124)}
            assertThrows(java.io.IOException::class.java){recover(digest="changed")}
            f.appendText("corrupted")
            assertThrows(java.io.IOException::class.java){recover()}
            f.delete()
            assertThrows(java.io.IOException::class.java){recover()}
        } finally {root.deleteRecursively()}
    }

    @Test fun realApi35Tic15363900ReceiptIsPermanentRegression() {
        val resource="/hunter/tic15363900/android-api35-7a1dad9-outcome.json"
        val bytes=checkNotNull(javaClass.getResourceAsStream(resource)).use{it.readBytes()}
        val sha=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        assertEquals("d4a5004b7f926863cb3c1f43457fbb2f9f5a3246e5f18fcb9b65bf883c6989f2",sha)
        val r=JSONObject(bytes.toString(Charsets.UTF_8))
        assertEquals(15363900L,r.getLong("tic"))
        assertEquals("NO_RECORDED_EVENTS",r.getString("campaign"))
        assertEquals("SOUTH_9_12",r.getString("seedPair"))
        assertEquals("CURSOR_COMMITTED",r.getString("event"))
        assertEquals("7a1dad9a6c8437bca33b61371b2abea6af2f786c",
            r.getJSONObject("receiptWriterBuild").getString("source_exact_git_commit"))
        val plan=r.getJSONObject("selectedPlan")
        assertEquals(11278,plan.getInt("seedTargetCount"))
        val products=r.getJSONArray("verifiedProducts")
        assertEquals(2,products.length())
        assertEquals(setOf(10,11),(0 until products.length()).map{products.getJSONObject(it).getInt("sector")}.toSet())
        assertEquals(26533,(0 until products.length()).sumOf{products.getJSONObject(it).getInt("retainedCadences")})
        val grids=r.getJSONArray("completedGrids")
        assertEquals(3,grids.length())
        assertEquals(6884,(0 until grids.length()).sumOf{grids.getJSONObject(it).getInt("completedGridPoints")})
        for(i in 0 until grids.length()) {
            val g=grids.getJSONObject(i)
            assertTrue(g.getBoolean("executed"))
            assertEquals(g.getLong("requestedGridPoints"),g.getLong("completedGridPoints"))
            assertEquals(0,g.getInt("remainingGridPoints"))
        }
        assertEquals(0,r.getInt("savedAfterHistoryCount"))
        assertEquals("hunter1|A_BELOW_THRESHOLD",r.getString("workerScientificDecision"))
        assertEquals("NOT_PERFORMED",r.getString("nullAdjudication"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",r.getString("fapStatus"))
    }
}
