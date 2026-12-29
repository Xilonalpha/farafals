package com.synthesis.service.worker

import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.predictSector
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

class HunterFixedBGateCaptureTest {
    private val rows=List(1800){i->
        val t=i/120.0
        val phase=t-floor(t+.5)
        val y=if(abs(phase)<.035) -.001 else if(i%2==0) .00005 else -.00005
        RawFitsCadence(t,1.0+y,y,.0001)
    }
    private fun geometry()=JSONObject().put("periodDays",1.0).put("epochBtjd",0.0)
        .put("durationHours",2.0).put("depthPpm",1000.0).put("relativeDepth",.001)
    @Test fun gateCaptureDoesNotChangeExistingKotlinRank() {
        val old=evaluateSealedKotlinTrial(geometry(),rows,rows,{}){_,_,_,_->true}
        val actual=evaluateSealedKotlinTrial(geometry(),rows,rows,{},true){_,_,_,_->true}
        val evidence=actual.getJSONObject("B_gateWindowEvidence")
        assertFalse(evidence.getBoolean("calibrationEligible"))
        assertTrue(evidence.isNull("completeFamilyStatistic"))
        assertEquals(4,evidence.getJSONArray("phases").length())
        val primary=evidence.getJSONArray("phases").getJSONObject(0)
        assertEquals("ACTUAL_GATE_OPERANDS_DIGEST",primary.getString("status"))
        assertEquals(actual.getInt("holdoutCovered"),primary.getInt("gateCovered"))
        assertEquals(actual.getInt("holdoutSupported"),primary.getInt("gateSupported"))
        assertTrue(primary.getString("operandsSha256").matches(Regex("[0-9a-f]{64}")))
        actual.remove("B_gateWindowEvidence")
        assertEquals(old.toString(),actual.toString())
    }
    @Test fun nativeAndKotlinEvidenceBindSameGateOperands() {
        val k=evaluateSealedKotlinTrial(geometry(),rows,rows,{},true){_,_,_,_->true}
        val n=evaluateSealedNativeTrial(geometry(),rows,rows,{},true){_,_,_,_->true}
        assertEquals(k.getJSONObject("B_gateWindowEvidence").toString(),n.getJSONObject("B_gateWindowEvidence").toString())
        val cap=HunterFixedBGateCapture()
        val check=predictSector(rows,0.0,1.0,2.0,.001,cap::retain)
        assertEquals(predictSector(rows,0.0,1.0,2.0,.001),check)
        assertEquals(k.getJSONObject("B_gateWindowEvidence").toString(),cap.receipt(check).toString())
    }
    @Test fun unavailableIsNotMeasuredZero() {
        val cap=HunterFixedBGateCapture()
        val check=predictSector(emptyList(),0.0,1.0,2.0,.001,cap::retain)
        val evidence=cap.receipt(check)
        for(i in 0..3) {
            val p=evidence.getJSONArray("phases").getJSONObject(i)
            assertEquals("UNAVAILABLE_NO_GATE_OPERANDS",p.getString("status"))
            assertFalse(p.has("operandsSha256"))
            assertFalse(p.has("maxSignedDeficitOverConditionalScale"))
        }
        assertFalse(evidence.getBoolean("calibrationEligible"))
    }
}
