package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import java.io.*
import org.json.JSONObject
import org.json.JSONArray
fun main(args:Array<String>){
 val record=JSONObject(File(args[1]).readText())
 val evidence=DataInputStream(BufferedInputStream(FileInputStream(args[0]))).use { d ->
    check(d.readInt()==0x524d4331)
    val sets=List(2){List(d.readInt()){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();RawFitsCadence(t,y,y,e)}}
    val m=HunterEphemeris(d.readLong(),d.readDouble(),d.readDouble(),d.readDouble());check(d.read()==-1)
    val roster=JSONArray().put(JSONObject().put("tic",m.tic).put("periodBits",m.periodDays.toRawBits().toString())
        .put("epochBits",m.epochBtjd.toRawBits().toString()).put("durationHoursBits",m.durationHours.toRawBits().toString()))
    val receipts=sets.map{rows->
        val capture=HunterResidualMaskCapture(1)
        val next=HunterResiduals.apply(rows,listOf(m),{},capture::retain)
        check(next==HunterResiduals.apply(rows,listOf(m)))
        val gate=HunterResiduals.residualGate(next,rows,rows.size)
        check(gate==HunterResiduals.ResidualGate.WITHIN)
        capture.receipt(rows,rows,next,gate,{}).also{check(validResidualMaskOperands(it,1))}
    }
    JSONObject().put("scope","ACTUAL_RESIDUAL_TRANSITION_NOT_FAP").put("calibrationEligible",false)
        .put("pass",1).put("maskCount",1).put("maskSequence",roster)
        .put("maskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(roster))
        .put("previousMaskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(JSONArray()))
        .put("A",receipts[0]).put("B",receipts[1])
 }
 val lanes=record.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
 val transition=(0 until lanes.length()).map{lanes.getJSONObject(it)}.single{it.optString("lane")=="RESIDUAL_CONTINUATION"&&it.getInt("pass")==1}
 val detail=transition.getJSONObject("detail")
 detail.put("maskResearchEvidence",evidence)
 check(verifyResidualTransitionBindings(record))
 println(evidence)
}
