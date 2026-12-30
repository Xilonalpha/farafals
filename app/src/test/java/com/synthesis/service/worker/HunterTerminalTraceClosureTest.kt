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
    private fun rebound(r:JSONObject):JSONObject {
        val e=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(r,r.getJSONObject("analysisLaneTrace"),
            r.getInt("preHistoryOperationalAlertEligibleCount"),null)
        r.put("terminalFamilyEndpoint",e);return e
    }
    private fun malformed(r:JSONObject,edit:(JSONObject)->Unit) {
        val c=JSONObject(r.toString());edit(c.getJSONObject("analysisLaneTrace"))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(c))
        val e=rebound(c)
        assertEquals("INCOMPLETE",e.getString("status"))
        assertTrue(e.getJSONArray("reasons").toString().contains("MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY"))
        assertTrue(e.isNull("completeFamilyMaximum"));assertFalse(e.getBoolean("calibrationEligible"))
    }
    @Test fun archivedHistoryRejectsFractionalOrdinalAndFinalLaneMutation(){
        val r=fixture();val e=rebound(r)
        assertEquals("UNRESOLVED",e.getString("status"))
        assertFalse(e.getJSONArray("reasons").toString().contains("MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY"))
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(r))
        malformed(r){it.getJSONArray("transitions").getJSONObject(0).put("ordinal",1.5)}
        malformed(r){val rows=it.getJSONArray("lanes");rows.put(JSONObject(rows.getJSONObject(0).toString()))}
        malformed(r){val a=it.getJSONArray("transitions");a.getJSONObject(a.length()-1).put("status","UNSUPPORTED_MUTATION")}
        malformed(r){val a=it.getJSONArray("transitions");a.getJSONObject(a.length()-1).getJSONObject("compactDetail").put("reason","UNSUPPORTED_MUTATION")}
    }
    @Test fun newlyEmittedTraceCanonicallyBindsAllCurrentDetailFields(){
        // Explicit synthetic trace; not an astronomical measurement.
        val a=HunterTargetOutcomeReceipt.AnalysisTrace()
        a.note("PHOTOMETRY_A","RETURNED_ADMITTED_SERIES",JSONObject().put("reason","FIXTURE").put("unprojectedNumeric",27))
        val trace=a.snapshot()
        assertEquals("CANONICAL_ALL_RETAINED_DETAILS_V1",trace.getString("transitionDetailBindingPolicy"))
        val tr=trace.getJSONArray("transitions");val last=tr.getJSONObject(tr.length()-1)
        assertTrue(last.getString("detailCanonicalSha256V1").matches(Regex("[0-9a-f]{64}")))
        val r=fixture().put("analysisLaneTrace",trace);val e=rebound(r)
        assertFalse(e.getJSONArray("reasons").toString().contains("MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY"))
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(r))
        malformed(r){t->val rows=t.getJSONArray("lanes");for(i in 0 until rows.length()){
            val row=rows.getJSONObject(i);if(row.getString("lane")=="PHOTOMETRY_A")row.getJSONObject("detail").put("unprojectedNumeric",28)
        }}
        malformed(r){t->val ts=t.getJSONArray("transitions");ts.getJSONObject(ts.length()-1).remove("detailCanonicalSha256V1")}
        malformed(r){t->t.put("transitionDetailBindingPolicy","UNKNOWN_POLICY")}
    }

}
