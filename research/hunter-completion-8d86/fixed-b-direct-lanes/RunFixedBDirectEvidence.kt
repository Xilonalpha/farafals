package com.synthesis.engine.xilon
import java.io.*
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Same original Kotlin joint fixed-clock B diagnostic, direct A winners only. */
fun main(args:Array<String>){
    require(args.size==1);val d=File(args[0]);val old=File(d,"../fixed-b-rank-lanes")
    fun hash(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
    val bytes=File(d,"DIRECT_PLAN.json").readBytes();val planSha="733077dfe352c131fb325c62f9b72b3fb13c4f4c2afe8c0f9c0d2f250f7a93ba";check(hash(bytes)==planSha)
    val plan=JSONObject(bytes.toString(Charsets.UTF_8));check(!plan.getBoolean("protected_access")&&plan.isNull("fap"))
    val r=File(old,"B_INPUTS.json").readBytes();check(hash(r)==plan.getString("B_input_manifest_sha256"));val inp=JSONObject(r.toString(Charsets.UTF_8)).getJSONArray("inputs")
    val cache=mutableMapOf<Long,List<RawFitsCadence>>();val spec=plan.getJSONObject("model_specification");val noises=spec.getJSONArray("models");val exp=spec.getDouble("exposure_days")
    val out=JSONArray();val rows=plan.getJSONArray("rows");var fits=0
    for(i in 0 until rows.length()){
        val q=rows.getJSONObject(i);val tic=q.getLong("tic");check(q.getJSONArray("prior_exact_rank_aliases").length()==0)
        val native=cache.getOrPut(tic){val m=(0 until inp.length()).map{inp.getJSONObject(it)}.single{it.getLong("tic")==tic};check(m.getString("B_fits_sha256")==q.getString("B_input_sha256"));val b=File(old,m.getString("file")).readBytes();check(hash(b)==m.getString("B_prepared_sha256"));DataInputStream(ByteArrayInputStream(b)).use{f->val n=f.readInt();check(n==m.getInt("rows"));List(n){val t=f.readDouble();val y=f.readDouble();val s=f.readDouble();RawFitsCadence(t,1+y,y,s)}.also{check(f.read()==-1)}}}
        val models=JSONArray();for(j in 0 until noises.length()){
            val m=noises.getJSONArray(j);val f=HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(native,q.getDouble("periodDays"),q.getDouble("epochBtjd"),q.getDouble("durationHours")/24,exp,HunterCorrelatedTransitDiagnostic.Noise(m.getDouble(0),m.getDouble(1)))
            val item=JSONObject().put("model",j)
            if(f==null){item.put("status","NO_ESTIMABLE_JOINT_FIT").put("fit",JSONObject.NULL)}else{fits++;val P=JSONArray();f.phases.forEach{ph->P.put(JSONObject().put("phase",ph.phase).put("coveredWindows",ph.coveredWindows).put("templateRows",ph.templateRows).put("signedDepth",ph.signedDepth).put("conditionalError",ph.conditionalError).put("primaryMinusControlDepth",ph.primaryMinusControlDepth?:JSONObject.NULL).put("differenceConditionalError",ph.differenceConditionalError?:JSONObject.NULL))};val cy=f.cycleConsistency;val C=if(cy==null)JSONObject.NULL else JSONObject().put("conditionalPrimaryScore",cy.conditionalPrimaryScore).put("primaryInformation",cy.primaryInformation).put("sumObservedScore",cy.sumObservedScore).put("cycles",JSONArray().also{ar->cy.cycles.forEach{c->ar.put(JSONObject().put("cycle",c.cycle).put("rows",c.rows).put("primaryTemplateRows",c.primaryTemplateRows).put("informationFraction",c.informationFraction).put("observedScore",c.observedScore).put("expectedScore",c.expectedScore).put("consistencyResidual",c.consistencyResidual).put("conditionalResidualError",c.conditionalResidualError?:JSONObject.NULL).put("leaveOneBlockDepth",c.leaveOneBlockDepth?:JSONObject.NULL).put("leaveOneBlockConditionalError",c.leaveOneBlockConditionalError?:JSONObject.NULL))}})
                item.put("status","CONDITIONAL_JOINT_FIT_RETURNED").put("fit",JSONObject().put("rows",f.rows).put("phases",P).put("cycleConsistency",C))
            };models.put(item)
        };out.put(JSONObject().put("tic",tic).put("lane",q.getString("lane")).put("geometry_provenance_sha256",q.getString("geometry_provenance_sha256")).put("models",models))
    }
    val f=File(d,"KOTLIN_DIRECT_B.json");check(f.createNewFile());f.writeText(JSONObject().put("scope","ORIGINAL_KOTLIN_DIRECT_FIXED_A_B_NOT_FAP").put("plan_sha256",planSha).put("rows",out).put("finite",fits).put("fap",JSONObject.NULL).toString(2)+"\n");println("DIRECT_CLOCKS=${out.length()} FINITE_FITS=$fits")
}
