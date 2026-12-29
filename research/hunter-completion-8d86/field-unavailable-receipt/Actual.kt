package com.synthesis.service.worker
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
fun main(args:Array<String>){
 val b=File(args[0]).readBytes();val hash=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
 check(hash=="6820980cc24b128d89f27cb46f181d118e5d1c5a2abe2e3bb3961aa14ec221a6")
 val record=JSONObject(b.toString(Charsets.UTF_8));val valid=HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(record)
 val method=HunterTargetOutcomeReceipt::class.java.getDeclaredMethod("prehistorySummary",JSONObject::class.java);method.isAccessible=true
 val summary=method.invoke(HunterTargetOutcomeReceipt,record) as? JSONObject
 if(valid){check(summary!=null&&summary.has("fieldCatalogs")&&summary.isNull("fieldCatalogs"));check(summary.getString("fieldStatus")=="UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK");check(summary.getString("catalogDisposition")=="TCE_REDETECTED"&&!summary.getBoolean("alertEligible"))}
 println(JSONObject().put("sourceReceipt",hash).put("exportRawCandidateEligible",valid).put("fieldCatalogs",summary?.opt("fieldCatalogs")?:JSONObject.NULL).put("fieldStatus",summary?.opt("fieldStatus")?:JSONObject.NULL).put("alertEligible",summary?.opt("alertEligible")?:JSONObject.NULL).put("fap",JSONObject.NULL).toString())
}
