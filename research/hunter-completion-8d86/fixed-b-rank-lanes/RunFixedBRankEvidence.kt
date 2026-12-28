package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Actual original Kotlin GLS diagnostic invoked at every admitted A-sealed clock.
 * No B timing optimisation, B hyperparameter tuning, threshold, or promotion. */
fun main(args:Array<String>){
    require(args.size==1)
    val dir=File(args[0]);fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02x".format(it)}
    val planSha="d5ec97f0c2883e122f128c47aa118cc56f24eb16ac696aea09fb57635a1f782a"
    val inputSha="4969cfffc612c1c6c5f13265b59e2c388fc45f25064e95d90cc19bccf742a606"
    val raw=File(dir,"B_RANK_PLAN.json").readBytes();check(hash(raw)==planSha)
    val inputRaw=File(dir,"B_INPUTS.json").readBytes();check(hash(inputRaw)==inputSha)
    val plan=JSONObject(raw.toString(Charsets.UTF_8));val inp=JSONObject(inputRaw.toString(Charsets.UTF_8));check(inp.getString("plan_sha256")==planSha)
    check(!plan.getBoolean("protected_access")&&plan.isNull("fap"))
    val inputs=inp.getJSONArray("inputs");val targets=plan.getJSONArray("targets");val noises=plan.getJSONArray("models");val exp=plan.getDouble("exposure_days")
    val all=JSONArray();var tested=0;var finite=0
    for(i in 0 until targets.length()){
        val target=targets.getJSONObject(i);val tic=target.getLong("tic");val ranks=target.getJSONArray("ranks")
        if(!target.getBoolean("native_cadence_eligible"))continue
        val meta=(0 until inputs.length()).map{inputs.getJSONObject(it)}.single{it.getLong("tic")==tic}
        check(meta.getString("B_fits_sha256")==target.getString("B_fits_sha256"))
        val b=File(dir,meta.getString("file")).readBytes();check(hash(b)==meta.getString("B_prepared_sha256"))
        val rows=DataInputStream(ByteArrayInputStream(b)).use{f->val n=f.readInt();check(n==meta.getInt("rows")&&n==target.getInt("B_rows"));List(n){val t=f.readDouble();val y=f.readDouble();val s=f.readDouble();RawFitsCadence(t,1+y,y,s)}.also{check(f.read()==-1)}}
        for(j in 0 until ranks.length()){
            val q=ranks.getJSONObject(j);check(!q.getBoolean("usesHoldoutFlux"));val p=q.getDouble("periodDays");val epoch=q.getDouble("epochBtjd");val duration=q.getDouble("durationHours")/24
            val models=JSONArray()
            for(k in 0 until noises.length()){
                val n=noises.getJSONArray(k);val noise=HunterCorrelatedTransitDiagnostic.Noise(n.getDouble(0),n.getDouble(1));tested++
                val fit=HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(rows,p,epoch,duration,exp,noise)
                val obj=JSONObject().put("model",k)
                if(fit==null){obj.put("status",if(duration>=p/4)"OUTSIDE_ORIGINAL_JOINT_DURATION_DOMAIN" else "NO_ESTIMABLE_JOINT_FIT").put("fit",JSONObject.NULL)}
                else{
                    finite++;val phases=JSONArray()
                    fit.phases.forEach{ph->phases.put(JSONObject().put("phase",ph.phase).put("coveredWindows",ph.coveredWindows).put("templateRows",ph.templateRows).put("signedDepth",ph.signedDepth).put("conditionalError",ph.conditionalError).put("primaryMinusControlDepth",ph.primaryMinusControlDepth?:JSONObject.NULL).put("differenceConditionalError",ph.differenceConditionalError?:JSONObject.NULL))}
                    val cy=fit.cycleConsistency
                    val cyc=if(cy==null)JSONObject.NULL else JSONObject().put("conditionalPrimaryScore",cy.conditionalPrimaryScore).put("primaryInformation",cy.primaryInformation).put("sumObservedScore",cy.sumObservedScore).put("cycles",JSONArray().also{ar->cy.cycles.forEach{c->ar.put(JSONObject().put("cycle",c.cycle).put("rows",c.rows).put("primaryTemplateRows",c.primaryTemplateRows).put("informationFraction",c.informationFraction).put("observedScore",c.observedScore).put("expectedScore",c.expectedScore).put("consistencyResidual",c.consistencyResidual).put("conditionalResidualError",c.conditionalResidualError?:JSONObject.NULL).put("leaveOneBlockDepth",c.leaveOneBlockDepth?:JSONObject.NULL).put("leaveOneBlockConditionalError",c.leaveOneBlockConditionalError?:JSONObject.NULL))}})
                    obj.put("status","CONDITIONAL_JOINT_FIT_RETURNED").put("fit",JSONObject().put("rows",fit.rows).put("phases",phases).put("cycleConsistency",cyc))
                }
                models.put(obj)
            }
            all.put(JSONObject().put("tic",tic).put("pass",q.getInt("pass")).put("lane",q.getString("lane")).put("rank",q.getInt("rank")).put("seal_sha256",q.getString("seal_sha256")).put("models",models))
        }
        println("TIC=$tic RANKS=${ranks.length()} TESTED=$tested FINITE=$finite")
    }
    val out=JSONObject().put("scope","ORIGINAL_KOTLIN_FIXED_A_CLOCK_JOINT_B_CONDITIONAL_EVIDENCE_NOT_CALIBRATION").put("plan_sha256",planSha).put("input_sha256",inputSha).put("tested",tested).put("finite",finite).put("FAP",JSONObject.NULL).put("calibrationEligible",false).put("rows",all)
    val f=File(dir,"KOTLIN_B_RANKS.json");check(f.createNewFile());f.writeText(out.toString(2)+"\n")
}
