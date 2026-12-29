import org.json.JSONObject
import java.io.File
    private fun exactInt(value:Any?):Int? =
        (value as? Number)?.toString()?.toBigDecimalOrNull()?.let{
            try{it.intValueExact()}catch(_:ArithmeticException){null}
        }

fun oldBoundary(record:JSONObject,e:JSONObject,productHash:String?):Boolean {
        val count=exactInt(e.opt("operationalAlertEligibleBeforeHistoryCount"))
        if(e.isNull("operationalAlertEligibleBeforeHistoryCount"))return e.isNull("operationalAlertEligibleBeforeHistory")
        val n=exactInt(record.opt("workerCandidateCountBeforeHistory"))?:return false
        return count!=null&&n>=0&&count in 0..n&&e.opt("operationalAlertEligibleBeforeHistory")== (count>0)&&
            e.optString("status")!="OUT_OF_SCOPE"&&productHash!=null&&
            record.optString("event") in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED")
}
fun main(args:Array<String>){
  var original=0
  var alteredAlert=0
  var alteredStatus=0
  var erased=0
  var alteredUnknown=0
  for(arg in args){
    val r=JSONObject(File(arg).readText())
    val e=r.getJSONObject("terminalFamilyEndpoint")
    val hash=e.getString("selectedProductBindingSha256")
    check(oldBoundary(r,e,hash));original++
    val status=JSONObject(e.toString()).put("operationalObservationStatus","WORKER_REVIEW_ALERT_ELIGIBLE_BEFORE_HISTORY")
    check(oldBoundary(r,status,hash));alteredStatus++
    val unknown=JSONObject(e.toString()).put("operationalAlertEligibleBeforeHistoryCount",JSONObject.NULL).put("operationalAlertEligibleBeforeHistory",JSONObject.NULL)
    check(oldBoundary(r,unknown,hash));erased++
    if(r.getInt("workerCandidateCountBeforeHistory")>0){
      val alert=JSONObject(e.toString()).put("operationalAlertEligibleBeforeHistoryCount",1).put("operationalAlertEligibleBeforeHistory",true)
      check(r.getInt("preHistoryOperationalAlertEligibleCount")==0)
      check(oldBoundary(r,alert,hash));alteredAlert++
    }
    val rawUnknown=JSONObject(r.toString()).put("preHistoryOperationalAlertEligibleCount",JSONObject.NULL)
    check(oldBoundary(rawUnknown,e,hash));alteredUnknown++
  }
  println("ORIGINAL_SUFFIX_ONLY originals="+original+" inconsistent_alert="+alteredAlert+" inconsistent_label="+alteredStatus+" erased_measured="+erased+" unknown_source_accepted_as_zero="+alteredUnknown)
}
