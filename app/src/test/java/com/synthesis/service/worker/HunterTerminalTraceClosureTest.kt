package com.synthesis.service.worker

import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterTerminalTraceClosureTest {
    private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
    private fun fixture():JSONObject {
        val raw=checkNotNull(javaClass.getResourceAsStream("/hunter/public-prehistory-s97s98.zip")).use{it.readBytes()}
        assertEquals("12c0b6ef55e3a45e6d9581e5b0b7ccce56701c2449223329a2a5608e453ec0c2",sha(raw))
        ZipInputStream(raw.inputStream()).use{z->
            while(true){
                val e=z.nextEntry?:break
                if(e.name=="terminal-receipt.json"){
                    val b=z.readBytes();assertEquals("72e502fd45296d79520e4878dd3474bbd0dabd916053743a06ec460a5a56d3d8",sha(b))
                    return JSONObject(b.toString(Charsets.UTF_8))
                }
            }
        }
        error("Pinned receipt missing")
    }
    private fun endpoint(r:JSONObject)=r.getJSONObject("terminalFamilyEndpoint")
    private fun reject(r:JSONObject,edit:(JSONObject)->Unit){
        val c=JSONObject(r.toString());edit(endpoint(c));assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(c))
    }
    @Test fun archivedTerminalTraceRejectsChangedReasonsOrStatus(){
        val r=fixture()
        val archived=endpoint(r)
        assertEquals("bbf07348721cb04115a71af59dcd15d4e99a0c26fb8d01f98e16fb61823da00d",
            archived.getString("selectedProductBindingSha256"))
        // The archived Android JSON serializer escapes slashes and retains
        // insertion order. The pinned host org.json does not promise either.
        // Never silently certify the old product-binding hash on a different
        // serializer. Re-derive an IN-MEMORY endpoint from the actual trace
        // using the same runtime as the validator, with no review bytes admitted.
        val rebound=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(r,
            r.getJSONObject("analysisLaneTrace"),r.getInt("preHistoryOperationalAlertEligibleCount"),null)
        assertNotEquals(archived.getString("selectedProductBindingSha256"),rebound.getString("selectedProductBindingSha256"))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(r))
        assertEquals(archived.getString("status"),rebound.getString("status"))
        assertEquals(archived.getJSONArray("reasons").toString(),rebound.getJSONArray("reasons").toString())
        assertEquals(archived.getJSONArray("unresolvedLanes").toString(),rebound.getJSONArray("unresolvedLanes").toString())
        r.put("terminalFamilyEndpoint",rebound)
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(r))
        val e=endpoint(r);assertEquals("UNRESOLVED",e.getString("status"))
        assertTrue(e.getJSONArray("reasons").toString().contains("LINKED_REVIEW_CONTENT_OR_PROVENANCE_UNRESOLVED"))
        reject(r){it.put("status","INCOMPLETE")}
        reject(r){it.put("unresolvedLanes",JSONArray().put(JSONObject().put("status","PENDING_REVIEW")))}
        reject(r){v->val a=v.getJSONArray("reasons");v.put("reasons",JSONArray((0 until a.length()).map{a.getString(it)}.filter{it!="LINKED_REVIEW_CONTENT_OR_PROVENANCE_UNRESOLVED"}))}
        reject(r){it.getJSONArray("reasons").put("UNSUPPORTED_REASON")}
        assertTrue(e.isNull("completeFamilyMaximum"));assertFalse(e.getBoolean("calibrationEligible"))
    }
    @Test fun explicitPendingLaneCannotBeExportedAsResolved(){
        val r=fixture();val trace=r.getJSONObject("analysisLaneTrace")
        trace.getJSONArray("lanes").getJSONObject(0).put("status","PENDING_REVIEW")
        val rebuilt=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(r,trace,r.getInt("preHistoryOperationalAlertEligibleCount"),null)
        r.put("terminalFamilyEndpoint",rebuilt)
        assertEquals("INCOMPLETE",rebuilt.getString("status"))
        assertTrue(rebuilt.getJSONArray("unresolvedLanes").length()>0)
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(r))
        reject(r){it.put("status","UNRESOLVED")}
        reject(r){it.put("unresolvedLanes",JSONArray())}
        reject(r){v->val a=v.getJSONArray("reasons");v.put("reasons",JSONArray((0 until a.length()).map{a.getString(it)}.filter{it!="REQUIRED_OR_CONDITIONAL_LANES_UNRESOLVED"}))}
        assertTrue(rebuilt.isNull("rankableStatisticId"));assertTrue(rebuilt.isNull("completeFamilyMaximum"));assertFalse(rebuilt.getBoolean("calibrationEligible"))
    }
}
