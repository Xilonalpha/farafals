package com.synthesis.engine.xilon
import java.io.*
import java.security.MessageDigest
import org.json.*
private fun sha(b: ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
 val d=File(args[0]);val root=d.parentFile.parentFile;val bytes=File(d,"PLAN.json").readBytes();check(sha(bytes)=="f0fa9adcfb220631a73e254e19080ccf20443a6f8f040ab3d92c7ecf5a32bbdc")
 val p=JSONObject(bytes.toString(Charsets.UTF_8));val rows=p.getJSONArray("rows");val out=JSONArray();check(rows.length()==6)
 for(i in 0 until rows.length()){
  val q=rows.getJSONObject(i);val f=File(root,q.getString("input"));val data=f.readBytes();check(sha(data)==q.getString("input_sha"));val r=DataInputStream(ByteArrayInputStream(data));val n=r.readInt();check(n>0);val t=DoubleArray(n);val y=DoubleArray(n);val e=DoubleArray(n);for(j in 0 until n){t[j]=r.readDouble();y[j]=r.readDouble();e[j]=r.readDouble()};check(r.read()==-1);val g=q.getJSONArray("geometry");val period=g.getDouble(0);val epoch=g.getDouble(1);val duration=g.getDouble(2)/24
  val fits=checkNotNull(HunterSweetReview.fit(t,y,period,epoch,duration));val a=JSONArray();for(v in fits)a.put(JSONObject().put("nominalPeriodDays",v.nominalPeriodDays).put("effectiveFitPeriodDays",v.effectiveFitPeriodDays).put("amplitudePpm",v.amplitudePpm).put("residualScaleErrorPpm",v.residualScaleErrorPpm).put("nominalAmplitudeRatioNotCalibrated",v.nominalAmplitudeRatio).put("outOfTransitRows",v.usedRows))
  val h=if(q.isNull("expected_harmonic"))null else checkNotNull(HunterFixedBoxHarmonicReview.fit(t,y,e,period,epoch,duration));out.put(JSONObject().put("index",i).put("sweet",a).put("harmonic",h?.let{JSONObject().put("rows",it.rows).put("inTransitRows",it.inTransitRows).put("boxDepthPpm",it.boxDepthPpm).put("boxConditionalWhiteErrorPpm",it.boxConditionalWhiteErrorPpm).put("harmonicAmplitudePpm",it.harmonicAmplitudePpm).put("harmonicMinusBoxWhiteLogLikelihood",it.harmonicMinusBoxWhiteLogLikelihood)}?:JSONObject.NULL))
 }
 File(d,"KOTLIN.json").writeText(JSONObject().put("scope",p.getString("scope")).put("rows",out).put("fap",JSONObject.NULL).toString(2)+"\n")
}
