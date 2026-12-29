package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

/** Research-only B diagnostic using exact original screening declarations.
 * Independent evaluation of frozen joint A fit; no nuisance adjustment on B. */
fun main(args:Array<String>){
    require(args.size==1)
    val d=File(args[0]);val old=File(d,"../nuisance")
    fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02x".format(it)}
    val pbytes=File(d,"PLAN.json").readBytes()
    check(hash(pbytes)=="42625f103627442cd255ff1ad6ecec59bc848837f3cb85777ad154cfc5a53521")
    val p=JSONObject(pbytes.toString(Charsets.UTF_8));check(p.getBoolean("no_B_fit")&&!p.getBoolean("calibrationEligible"))
    val fitBytes=File(d,"FIT_A_JOINT.json").readBytes()
    check(hash(fitBytes)=="910d405e4a9b36c29ad84c78264547f7201374a36fb371a6400367dce034777a")
    check(hash(File(d,"A_CHECKED.json").readBytes())=="4d0f85c35b65b969ecc8ad0ceba2666edc8fc5be871c00aaf5af3c077b4910f9")
    val fits=JSONArray(fitBytes.toString(Charsets.UTF_8))
    val raw=File(old,"B.bin").readBytes();val meta=p.getJSONObject("data").getJSONObject("B");check(hash(raw)==meta.getString("sha256"))
    val rows=DataInputStream(ByteArrayInputStream(raw)).use { f ->
        val n=f.readInt();check(n==meta.getInt("rows"));List(n){val t=f.readDouble();val y=f.readDouble();val s=f.readDouble();RawFitsCadence(t,1+y,y,s)}.also{check(f.read()==-1)}
    }
    fun transit(a:JSONArray)=HunterJointTransitDiagnostic.FixedTransit(a.getDouble(0),a.getDouble(1),a.getDouble(2))
    val primary=transit(p.getJSONArray("primary"));val nuisance=p.getJSONArray("nuisance")
    val second=transit(nuisance.getJSONObject(0).getJSONArray("template"))
    val third=transit(nuisance.getJSONObject(1).getJSONArray("template"))
    val e=120.0/86400
    fun checked(x:List<RawFitsCadence>):JSONObject{
        val q=predictSector(x,primary.epoch,primary.period,primary.durationDays*24,3132.360857521215/1e6)
        return JSONObject().put("status",q.status).put("covered",q.covered).put("supported",q.supported).put("control",q.control).put("controls",JSONArray().also{j->q.controls.forEach{j.put(JSONArray().put(it.percent).put(it.covered).put(it.hits))}})
    }
    val out=JSONArray().put(checked(rows))
    for(i in 0 until fits.length()){
        val a=fits.getJSONObject(i);check(a.getInt("noise_index")==i)
        val c=a.getJSONArray("coefficients");val v2=c.getDouble(3);val v3=c.getDouble(4)
        val adjusted=rows.map{r->r.copy(detrendedFlux=r.detrendedFlux+v2*second.exposureProfile(r.btjd,e)+v3*third.exposureProfile(r.btjd,e))}
        out.put(checked(adjusted))
    }
    val f=File(d,"KOTLIN_B_FIXED.json");check(f.createNewFile());f.writeText(out.toString(2)+"\n")
    println("EXACT_KOTLIN_FIXED_B_DIAGNOSTICS="+out.length())
}
