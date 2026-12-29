package com.synthesis.service.worker

import com.synthesis.engine.xilon.*
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class HunterResidualMaskCustodyTest {
    private fun rows(start:Double)=List(1000){RawFitsCadence(start+it*.02,1.0,0.0,.001)}
    private val one=HunterEphemeris(1,4.0,1.0,2.4)
    private fun bits(m:HunterEphemeris)=JSONObject().put("tic",m.tic).put("periodBits",m.periodDays.toRawBits().toString())
        .put("epochBits",m.epochBtjd.toRawBits().toString()).put("durationHoursBits",m.durationHours.toRawBits().toString())
    private fun observed(original:List<RawFitsCadence>,prev:List<RawFitsCadence>,masks:List<HunterEphemeris>):Pair<List<RawFitsCadence>,JSONObject> {
        val capture=HunterResidualMaskCapture(masks.size)
        val next=HunterResiduals.apply(original,masks,{},capture::retain)
        assertEquals(HunterResiduals.apply(original,masks),next)
        val gate=HunterResiduals.residualGate(next,prev,original.size)
        val evidence=capture.receipt(original,prev,next,gate,{})
        assertTrue(evidence.toString(),validResidualMaskOperands(evidence,masks.size))
        return next to evidence
    }
    @Test fun exactMaskAndFirstMatchOrderPreserveOriginalGate() {
        val original=rows(0.0)
        val (next,first)=observed(original,original,listOf(one))
        assertEquals("WITHIN",first.getString("gate"));assertTrue(next.size<original.size)
        val (_,duplicate)=observed(original,next,listOf(one,one))
        assertEquals("NO_PROGRESS",duplicate.getString("gate"))
        assertEquals(0,duplicate.getJSONArray("firstMatchCounts").getInt(1))
        assertEquals(first.getString("remainingCadenceOrderSha256"),duplicate.getString("remainingCadenceOrderSha256"))
        assertFalse(validResidualMaskOperands(JSONObject(first.toString()).put("remainingRows",next.size-1),1))
        assertFalse(validResidualMaskOperands(JSONObject(first.toString()).put("gate","SHORT_SPAN"),1))
    }
    @Test fun allGatePrioritiesRemainExact() {
        fun g(n:Int,p:Int,o:Int,s:Double?)=HunterResiduals.residualGateFromOperands(n,p,o,s).name
        assertEquals("FEW_CADENCES",g(199,500,500,null))
        assertEquals("LOW_RETENTION",g(300,500,500,20.0))
        assertEquals("NO_REMOVAL",g(500,500,500,20.0))
        assertEquals("SHORT_SPAN",g(400,500,500,3.0))
        assertEquals("NO_PROGRESS",g(400,401,500,20.0))
        assertEquals("WITHIN",g(400,500,500,20.0))
    }
    @Test fun terminalGridLinksRejectChangedMembershipAndRetainLegacyAbsence() {
        val a=rows(0.0);val b=rows(40.0)
        val (_,ar)=observed(a,a,listOf(one));val (_,br)=observed(b,b,listOf(one))
        val masks=JSONArray().put(bits(one))
        val before=HunterTargetOutcomeReceipt.canonicalEvidenceSha256(JSONArray())
        val after=HunterTargetOutcomeReceipt.canonicalEvidenceSha256(masks)
        val evidence=JSONObject().put("scope","ACTUAL_RESIDUAL_TRANSITION_NOT_FAP").put("calibrationEligible",false)
            .put("pass",1).put("maskCount",1).put("maskSequence",masks).put("maskSequenceSha256",after)
            .put("previousMaskSequenceSha256",before).put("A",ar).put("B",br)
        val detail=JSONObject().put("gateA",ar.getString("gate")).put("gateB",br.getString("gate"))
            .put("remainingA",ar.getInt("remainingRows")).put("remainingB",br.getInt("remainingRows"))
            .put("maskBits",bits(one)).put("maskResearchEvidence",evidence)
        fun grid(pass:Int,count:String,sha:String,mask:String)=JSONObject().put("pass",pass)
            .put("gridExecutionScope",JSONObject().put("appliedMaskSequenceSha256",mask)
                .put("residualDiscoveryCadences",ar.getInt(count)).put("residualValidationCadences",br.getInt(count))
                .put("residualDiscoveryCadenceOrderSha256",ar.getString(sha))
                .put("residualValidationCadenceOrderSha256",br.getString(sha)))
        val record=JSONObject().put("completedGrids",JSONArray().put(grid(1,"previousRows","previousCadenceOrderSha256",before))
            .put(grid(2,"remainingRows","remainingCadenceOrderSha256",after)))
            .put("analysisLaneTrace",JSONObject().put("lanes",JSONArray().put(JSONObject().put("pass",1)
                .put("lane","RESIDUAL_CONTINUATION").put("status","MASK_DATA_POLICY_EVALUATED").put("detail",detail))
                .put(JSONObject().put("pass",1).put("lane","PASS_BRANCH_END").put("status","RESIDUAL_CONTINUES")
                    .put("detail",JSONObject().put("reason","RESIDUAL_MASK_POLICY_WITHIN")))))
        assertTrue(verifyResidualTransitionBindings(record))
        val corrupt=JSONObject(record.toString());corrupt.getJSONArray("completedGrids").getJSONObject(1)
            .getJSONObject("gridExecutionScope").put("residualValidationCadenceOrderSha256","0".repeat(64))
        assertFalse(verifyResidualTransitionBindings(corrupt))
        val legacy=JSONObject(record.toString());legacy.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            .getJSONObject(0).getJSONObject("detail").remove("maskResearchEvidence")
        assertTrue(verifyResidualTransitionBindings(legacy))
    }
}
