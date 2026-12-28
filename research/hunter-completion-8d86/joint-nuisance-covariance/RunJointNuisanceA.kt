package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

/** Research-only direct call of the existing arbitrary-column solver.
 * Reflection avoids changing its visibility or production code. */
fun main(args:Array<String>){
    require(args.size==1)
    val d=File(args[0]); val previous=File(d,"../nuisance");val bytes=File(d,"PLAN.json").readBytes()
    fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02x".format(it)}
    check(hash(bytes)=="42625f103627442cd255ff1ad6ecec59bc848837f3cb85777ad154cfc5a53521")
    val p=JSONObject(bytes.toString(Charsets.UTF_8));check(p.getBoolean("no_B_fit")&&!p.getBoolean("calibrationEligible"))
    fun transit(a:JSONArray)=HunterJointTransitDiagnostic.FixedTransit(a.getDouble(0),a.getDouble(1),a.getDouble(2))
    fun read(name:String):List<HunterJointTransitDiagnostic.Sample>{
        val raw=File(previous,"$name.bin").readBytes();val meta=p.getJSONObject("data").getJSONObject(name);check(hash(raw)==meta.getString("sha256"))
        return DataInputStream(ByteArrayInputStream(raw)).use { f ->
            val n=f.readInt();check(n==meta.getInt("rows"));List(n){val t=f.readDouble();val y=f.readDouble();val s=f.readDouble();HunterJointTransitDiagnostic.Sample(t,y,1/(s*s))}.also{check(f.read()==-1)}
        }
    }
    val templates=listOf(transit(p.getJSONArray("primary")),transit(p.getJSONArray("nuisance").getJSONObject(0).getJSONArray("template")),transit(p.getJSONArray("nuisance").getJSONObject(1).getJSONArray("template")))
    val e=120.0/86400
    val profiles:List<(Double)->Double> = templates.map { t -> { x:Double -> t.exposureProfile(x,e) } }
    val a=read("A")
    val engine=HunterCorrelatedTransitDiagnostic
    val solve=engine.javaClass.declaredMethods.single{it.name=="solveProfiles"&&it.parameterCount==5}.also{it.isAccessible=true}
    val models=p.getJSONArray("models");val fits=JSONArray()
    fun array(v:DoubleArray)=JSONArray().also{j->v.forEach{j.put(it)}}
    for(i in 0 until models.length()){
        val m=models.getJSONArray(i);val noise=HunterCorrelatedTransitDiagnostic.Noise(m.getDouble(0),m.getDouble(1))
        val f=checkNotNull(solve.invoke(engine,a.asSequence(),profiles,noise,({} as ()->Unit),null))
        fun method(name:String,n:Int)=f.javaClass.declaredMethods.single{it.name==name&&it.parameterCount==n}.also{it.isAccessible=true}
        val coef=method("getCoeff",0).invoke(f) as DoubleArray
        val rows=method("getRows",0).invoke(f) as Long
        check(rows==a.size.toLong()&&coef.size==5)
        val inverse=method("inverseMultiply",1)
        val cov=JSONArray()
        for(j in coef.indices){
            val column=inverse.invoke(f,DoubleArray(coef.size).also{it[j]=1.0}) as DoubleArray
            check(column.all{it.isFinite()});cov.put(array(column))
        }
        fits.put(JSONObject().put("noise_index",i).put("coefficients",array(coef)).put("covariance_columns",cov).put("rows",rows))
    }
    // Seal before B opens. The runner does not read B at all.
    val out=File(d,"FIT_A_JOINT.json");check(out.createNewFile());out.writeText(fits.toString(2)+"\n")
    println("ACTUAL_KOTLIN_UNCHANGED_SOLVER_JOINT_A_FITS="+fits.length()+" A_ROWS="+a.size+" B_UNOPENED NO_FAP")
}
