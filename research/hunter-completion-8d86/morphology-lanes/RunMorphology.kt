package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray
import kotlin.math.abs

private fun hash(b: ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
    require(args.size==1)
    val d=File(args[0]); val input=File(d,"INPUTS.json").readBytes()
    check(hash(input)=="d80b6a1770a0fe2e043f2489e23ec2dea9591f4786bf1d19fdd52a45b3b25d29")
    val p=JSONObject(input.toString(Charsets.UTF_8)); val inputs=p.getJSONArray("inputs"); val rows=p.getJSONArray("rows")
    check(inputs.length()==3 && rows.length()==140)
    val data=mutableMapOf<Triple<Long,Int,String>,List<RawFitsCadence>>()
    val receipts=JSONArray()
    for(i in 0 until inputs.length()){
        val q=inputs.getJSONObject(i);val tic=q.getLong("tic");val prods=q.getJSONObject("products")
        for(side in listOf("FITS_A","FITS_B")){
            val k=prods.getJSONObject(side);val raw=File(File(d.parentFile,"mono-screen-lane"),k.getString("input_filename")).readBytes()
            check(hash(raw)==k.getString("input_sha256"));val n=k.getInt("rawRows");val t=DoubleArray(n);val f=DoubleArray(n);val e=DoubleArray(n)
            DataInputStream(ByteArrayInputStream(raw)).use { r -> check(r.readInt()==n);for(j in 0 until n){t[j]=r.readDouble();f[j]=r.readDouble();e[j]=r.readDouble()};check(r.read()==-1)}
            val trend=k.getString("trend")
            check(trend in listOf("NATIVE_GROUPED_MEDIAN_TREND_WHEN_OVER_3600_V1","LEGACY_GROUPED_MEDIAN_V1"))
            val series=detrendLightCurve(t,f,e,preserveNativeSampling=trend.startsWith("NATIVE"),hunterGroupedTrend=trend.startsWith("NATIVE"))
            check(series.size==k.getInt("retained"));data[Triple(tic,1,side)]=series
            fun save(pass:Int,points:List<RawFitsCadence>){
                val output=ByteArrayOutputStream();DataOutputStream(output).use{w->w.writeInt(points.size);for(x in points){w.writeDouble(x.btjd);w.writeDouble(x.detrendedFlux);w.writeDouble(checkNotNull(x.fluxError))}}
                val bytes=output.toByteArray();val name="$tic-$pass-$side.bin";File(d,name).writeBytes(bytes)
                receipts.put(JSONObject().put("tic",tic).put("pass",pass).put("side",side).put("rows",points.size).put("seriesSha256",hash(bytes)).put("filename",name))
            }
            save(1,series)
            if(!q.isNull("mask")){
                val m=q.getJSONObject("mask");check(m.getString("maskBasis")=="LOCAL_A_EPHEMERIS");val b=m.getJSONObject("maskBits");val g=m.getJSONObject("mask")
                val e0=HunterEphemeris(tic,Double.fromBits(b.getString("periodBits").toLong()),Double.fromBits(b.getString("epochBits").toLong()),Double.fromBits(b.getString("durationHoursBits").toLong()))
                check(e0.periodDays==g.getDouble("periodDays")&&e0.epochBtjd==g.getDouble("epochBtjd")&&e0.durationHours==g.getDouble("durationHours"))
                val masked=HunterResiduals.apply(series,listOf(e0));check(masked.size==m.getInt(if(side=="FITS_A")"remainingA" else "remainingB"))
                data[Triple(tic,2,side)]=masked;save(2,masked)
            }
        }
    }
    val results=JSONArray()
    fun stat(s:OddEvenSecondaryStats)=JSONObject().put("oddDepthPpm",s.oddDepthPpm?:JSONObject.NULL).put("evenDepthPpm",s.evenDepthPpm?:JSONObject.NULL).put("oddEvenSigmaDiff",s.oddEvenSigmaDiff?:JSONObject.NULL).put("secondaryDepthPpm",s.secondaryDepthPpm?:JSONObject.NULL).put("secondarySnr",s.secondarySnr?:JSONObject.NULL).put("secondaryErrorPpm",s.secondaryErrorPpm?:JSONObject.NULL).put("passesVeto",PlanetHunterPolicy.passesVeto(s.oddEvenSigmaDiff,s.secondarySnr)).put("evidenceStatus",PlanetHunterPolicy.morphologyEvidenceStatus(s.oddEvenSigmaDiff,s.secondarySnr))
    for(i in 0 until rows.length()){
        val q=rows.getJSONObject(i);val tic=q.getLong("tic");val pass=q.getInt("pass_number");val g=q.getJSONArray("geometry");val sides=JSONArray()
        for((j,side) in listOf("FITS_A","FITS_B").withIndex()){
            val pts=checkNotNull(data[Triple(tic,pass,side)])
            val s=stat(computeOddEvenAndSecondary(pts,g.getDouble(0),g.getDouble(1),g.getDouble(2)))
            // Do not change the original source or abandon mismatches. Output the actual value.
            s.put("side",side).put("archivedVeto",q.getJSONArray("worker_veto").getBoolean(j))
            sides.put(s)
        }
        results.put(JSONObject().put("index",i).put("sides",sides))
    }
    File(d,"KOTLIN.json").writeText(JSONObject().put("scope",p.getString("scope")).put("inputs",receipts).put("results",results).put("fap",JSONObject.NULL).toString(2)+"\n")
    println("original Kotlin morphology: 140 A-only frozen geometries x 2 sides")
}
