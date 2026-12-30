package com.synthesis.service.worker
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
class HunterMonoTerminalBindingTest {
 private fun product(i:Int, event:Boolean):JSONObject {
  val sha=i.toString(16).padStart(64,'0');val o=if(event)"SCREEN_DIP" else "ZERO_QUALIFYING_GROUPS";val q=if(event)1 else 0
  return JSONObject().put("sector",i).put("filename","synthetic-$i.fits").put("sha256",sha).put("retainedCadences",240)
   .put("dipScreenOutcome",o).put("qualifyingThresholdGroups",q).put("researchMonoOperands",JSONObject().put("schema","HUNTER_MONO_OPERANDS_V1").put("inputRows",240).put("usableRows",240).put("preparedSeriesSha256","a".repeat(64)).put("testedCadences",240).put("belowThresholdCadences",3*q).put("nonfiniteStandardizedDeficits",0).put("allGroups",q).put("qualifyingGroups",q).put("longestGroup",3*q).put("groupRosterSha256","b".repeat(64)).put("outcome",o))
 }
 private fun event(p:JSONObject)=JSONObject().put("sha256",p.getString("sha256")).put("filename",p.getString("filename")).put("sector",p.getInt("sector"))
 @Test fun allEarlierProductPreimagesSurviveFinalLane() {
  val trace=HunterTargetOutcomeReceipt.AnalysisTrace();val products=JSONArray();val events=JSONArray()
  for(i in 1..3){val p=product(i,i!=2);products.put(p);if(i!=2)events.put(event(p));trace.note("MONO_PRODUCT","SCREEN_PRODUCT_RETURNED",p,0)}
  trace.note("MONO_SCREEN","SCREEN_RETURNED",HunterMonoReceipt.researchScreenDetail(3,products,events,true),0)
  val snapshot=trace.snapshot();val lanes=snapshot.getJSONArray("lanes");val detail=(0 until lanes.length()).map{lanes.getJSONObject(it)}.single{it.getString("lane")=="MONO_SCREEN"}.getJSONObject("detail")
  val prior=snapshot.getJSONArray("transitions");val transitions=(0 until prior.length()).map{prior.getJSONObject(it)}.filter{it.getString("lane")=="MONO_PRODUCT"}
  val retained=detail.getJSONArray("productReceipts");assertEquals(3,retained.length());assertEquals(3,transitions.size)
  for(i in 0..2) assertEquals(transitions[i].getString("detailCanonicalSha256V1"),HunterTargetOutcomeReceipt.canonicalEvidenceSha256(retained.getJSONObject(i)))
  assertEquals(2,detail.getJSONArray("candidateDipProductShas").length());assertTrue(detail.getBoolean("allRequestedProductsScreened"))
 }
 @Test fun incompleteAndInvalidRosterFailClosed() {
  val p=product(1,false);val rows=JSONArray().put(p);val empty=JSONArray()
  assertFalse(HunterMonoReceipt.researchScreenDetail(3,rows,empty,false).getBoolean("allRequestedProductsScreened"))
  assertTrue(runCatching{HunterMonoReceipt.researchScreenDetail(3,rows,empty,true)}.isFailure)
  assertTrue(runCatching{HunterMonoReceipt.researchScreenDetail(2,JSONArray().put(p).put(p),empty,true)}.isFailure)
  assertTrue(runCatching{HunterMonoReceipt.researchScreenDetail(1,rows,JSONArray().put(event(p)),true)}.isFailure)
  val fraction=JSONObject(p.toString());fraction.getJSONObject("researchMonoOperands").put("testedCadences",240.5)
  assertTrue(runCatching{HunterMonoReceipt.researchScreenDetail(1,JSONArray().put(fraction),empty,true)}.isFailure)
 }
}
