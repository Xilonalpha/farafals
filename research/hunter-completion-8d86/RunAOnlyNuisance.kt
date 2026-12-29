package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

/** Development regression only: original diagnostic, no B fit and no acceptance change. */
fun main(args:Array<String>){
    require(args.size==1)
    val dir=File(args[0]); val bytes=File(dir,"PLAN.json").readBytes()
    fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02x".format(it)}
    check(hash(bytes)=="0761cb3598ecc1aaf337d477e376fde579d9bfd4b988b4162b0afbd8e20bee3c")
    val p=JSONObject(bytes.toString(Charsets.UTF_8));check(p.getBoolean("no_B_fit")&&!p.getBoolean("calibrationEligible"))
    fun transit(a:JSONArray)=HunterJointTransitDiagnostic.FixedTransit(a.getDouble(0),a.getDouble(1),a.getDouble(2))
    fun read(name:String):List<HunterJointTransitDiagnostic.Sample>{
        val raw=File(dir,"$name.bin").readBytes();val meta=p.getJSONObject("data").getJSONObject(name);check(hash(raw)==meta.getString("sha256"))
        return DataInputStream(ByteArrayInputStream(raw)).use { f ->
            val n=f.readInt();check(n==meta.getInt("rows"));List(n){val t=f.readDouble();val y=f.readDouble();val s=f.readDouble();HunterJointTransitDiagnostic.Sample(t,y,1/(s*s))}.also{check(f.read()==-1)}
        }
    }
    val a=read("A");val primary=transit(p.getJSONArray("primary"));val nuisance=p.getJSONArray("nuisance");val models=p.getJSONArray("models");val exp=120.0/86400
    val fits=JSONArray();val ts=ArrayList<HunterJointTransitDiagnostic.FixedTransit>()
    for(i in 0 until nuisance.length()){
        val q=nuisance.getJSONObject(i);val second=transit(q.getJSONArray("template"));ts.add(second)
        for(j in 0 until models.length()){
            val n=models.getJSONArray(j);val noise=HunterCorrelatedTransitDiagnostic.Noise(n.getDouble(0),n.getDouble(1));val f=checkNotNull(HunterCorrelatedTransitDiagnostic.fit(a.asSequence(),primary,second,exp,noise))
            fits.put(JSONObject().put("tce",q.getString("tce")).put("model",j).put("primaryDepth",f.primaryDepth).put("primaryConditionalError",f.primaryConditionalError).put("secondaryDepth",f.secondaryDepth).put("secondaryConditionalError",f.secondaryConditionalError).put("intercept",f.baseline).put("slopePerDay",f.baselineSlopePerDay).put("rows",f.rows))
        }
    }
    // Entire A fit is sealed on disk before B bytes are opened. Only B times
    // enter the fixed exposure-integrated template. No parameter estimated on B.
    val out=File(dir,"fit-A.json");check(out.createNewFile());out.writeText(fits.toString(2)+"\n")
    val b=read("B");DataOutputStream(BufferedOutputStream(FileOutputStream(File(dir,"profile-B.bin")))).use { f -> f.writeInt(b.size);for(row in b){for(t in ts)f.writeDouble(t.exposureProfile(row.time,exp))} }
    println("EXACT_KOTLIN_A_ONLY_FITS="+fits.length()+" A_ROWS="+a.size+" B_PROFILE_ROWS="+b.size+" NO_B_FIT_NO_FAP")
}
