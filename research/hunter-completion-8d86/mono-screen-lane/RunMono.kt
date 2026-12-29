package com.synthesis.engine.xilon

import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

private fun hash(b: ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
    require(args.size==1)
    val d=File(args[0]); val input=File(d,"INPUTS.json").readBytes()
    check(hash(input)=="05612f06d8b19700dd7abcc5640b2d8da4fdbcb8f91f9f46ad0bba7cd4786c74")
    val plan=JSONObject(input.toString(Charsets.UTF_8)); val items=plan.getJSONArray("inputs")
    check(items.length()==6)
    val results=JSONArray()
    for(i in 0 until items.length()){
        val k=items.getJSONObject(i);val raw=File(d,k.getString("filename")).readBytes()
        check(hash(raw)==k.getString("input_sha256"))
        val n=k.getInt("rawCadences");val t=DoubleArray(n);val f=DoubleArray(n);val e=DoubleArray(n)
        DataInputStream(ByteArrayInputStream(raw)).use { r ->
            check(r.readInt()==n);for(j in 0 until n){t[j]=r.readDouble();f[j]=r.readDouble();e[j]=r.readDouble()}
            check(r.read()==-1)
        }
        // Exactly the existing screenMono photometry policy, rather than the periodic grouped trend.
        val points=detrendLightCurve(t,f,e,preserveNativeSampling=true,hunterGroupedTrend=false)
        val output=ByteArrayOutputStream()
        DataOutputStream(output).use { w ->
            w.writeInt(points.size)
            for(x in points){w.writeDouble(x.btjd);w.writeDouble(x.rawFlux);w.writeDouble(x.detrendedFlux);w.writeDouble(checkNotNull(x.fluxError));w.writeDouble(checkNotNull(x.rawFluxError))}
        }
        val bytes=output.toByteArray();File(d,k.getString("filename")+".normalized").writeBytes(bytes)
        var status:String?=null;var groups:Int?=null
        val dip=measureIsolatedDip(points){outcome,nGroups->check(status==null);status=outcome.name;groups=nGroups}
        val event=dip?.let { v -> JSONObject().put("epoch",v.epochBtjd).put("before",v.beforeBtjd).put("firstBelow",v.firstBelowBtjd).put("lastBelow",v.lastBelowBtjd).put("after",v.afterBtjd).put("cadenceSeconds",v.cadenceSeconds).put("baseline",v.baseline).put("robustScatter",v.robustScatter).put("eventMedian",v.eventMedianFlux).put("depthPpm",v.relativeDepthPpm?:JSONObject.NULL).put("below",v.belowThresholdCadences).put("distinct",v.distinctUsableCadences).put("firstHalfDepthPpm",v.firstHalfMedianRelativeDepthPpm?:JSONObject.NULL).put("secondHalfDepthPpm",v.secondHalfMedianRelativeDepthPpm?:JSONObject.NULL).put("thresholdLowerHours",v.lowerThresholdWidthHours).put("thresholdUpperHours",v.upperThresholdWidthHours) }
        results.put(JSONObject().put("tic",k.getLong("tic")).put("sector",k.getInt("sector")).put("input_sha256",hash(raw)).put("normalized_sha256",hash(bytes)).put("rows",points.size).put("outcome",checkNotNull(status)).put("groups",groups?:JSONObject.NULL).put("event",event?:JSONObject.NULL))
    }
    File(d,"KOTLIN.json").writeText(JSONObject().put("scope",plan.getString("scope")).put("results",results).put("probability",JSONObject.NULL).toString(2)+"\n")
    println("original Kotlin native mono screen 6 products; no probability")
}
