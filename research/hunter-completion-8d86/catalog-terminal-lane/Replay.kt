package com.synthesis.engine.xilon
import com.synthesis.service.worker.HunterExoMast
import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import java.io.*
import java.security.MessageDigest
import org.json.*
private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
 val d=File(args[0]); val root=d.parentFile.parentFile; val raw=File(d,"PLAN.json").readBytes(); check(sha(raw)=="00eecbce7c05aabbbc35ceb97562cf1b447363de3c4adec6bc25c7965543397f")
 fun read(f:String,h:String):ByteArray=File(root,f).readBytes().also{check(sha(it)==h)}
 val p=JSONObject(raw.toString(Charsets.UTF_8)); val results=JSONArray()
 for(i in 0 until p.getJSONArray("rows").length()){
  val q=p.getJSONArray("rows").getJSONObject(i);val tic=q.getLong("tic");val g=q.getJSONArray("geometry");val local=HunterEphemeris(tic,g.getDouble(0),g.getDouble(1),g.getDouble(2));val times=mutableListOf<Double>()
  val series=q.getJSONArray("series");for(j in 0 until series.length()){val s=series.getJSONObject(j);DataInputStream(ByteArrayInputStream(read(s.getString("file"),s.getString("sha")))).use{r->repeat(r.readInt()){times.add(r.readDouble());r.readDouble();r.readDouble()};check(r.read()==-1)}}
  val start=times.first();val end=times.last();val a=JSONArray();val source=q.getJSONArray("sources");val refs=HunterExoMast.list(read(q.getString("listing"),q.getString("listingSHA")).toString(Charsets.UTF_8));check(refs.size==source.length())
  fun compare(e:HunterEphemeris):JSONObject {val m=HunterTceMatcher.compare(local,e,start,end);return JSONObject().put("period",e.periodDays).put("epoch",e.epochBtjd).put("duration",e.durationHours).put("match",m?.let{JSONObject().put("ratio",it.multiplier).put("localLonger",it.localPeriodIsLonger).put("periodError",it.relativePeriodError).put("maxPhaseError",it.maximumPhaseErrorDays).put("allowedPhaseError",it.allowedPhaseErrorDays).put("events",it.predictedLongEvents).put("pairedCoverage",HunterTceMatcher.hasPairedCoverage(it,local,e,times.asSequence()))}?:JSONObject.NULL)}
  for(j in refs.indices){val s=source.getJSONObject(j);val ref=refs[j];check(ref.label==s.getString("label"));val e=HunterExoMast.ephemeris(read(s.getString("file"),s.getString("sha")).toString(Charsets.UTF_8),tic,ref);a.put(compare(e).put("label",ref.label))}
  val c=JSONArray(read(q.getString("confirmed"),q.getString("confirmedSHA")).toString(Charsets.UTF_8));val cr=JSONArray();for(j in 0 until c.length()){val v=c.getJSONObject(j)
  fun s(k:String)=v.optString(k).takeIf{!v.isNull(k)}
  fun n(k:String)=v.optDouble(k).takeIf{it.isFinite()}
  fun z(k:String)=n(k)?.toInt()
  val dto=ConfirmedExoplanetDto(s("tic_id"),n("pl_tranmid"),s("pl_tranmid_systemref"),n("pl_orbper"),n("pl_trandur"),z("pl_orbperlim"),z("pl_tranmidlim"),s("pl_orbper_reflink"),s("pl_tranmid_reflink"),n("pl_orbpererr1"),n("pl_orbpererr2"),n("pl_tranmiderr1"),n("pl_tranmiderr2"));val t=dto.catalogTiming(requireMeasuredFlags=true);cr.put(JSONObject().put("label",s("pl_name")).put("frame",s("pl_tranmid_systemref")).put("timing",t?.let{compare(it.ephemeris).put("direct",it.supportsDirectMatch(local,start,end))}?:JSONObject.NULL))}
  results.put(JSONObject().put("tic",tic).put("start",start).put("end",end).put("cadences",times.size).put("tce",a).put("confirmed",cr))
 }
 File(d,"KOTLIN.json").writeText(JSONObject().put("result",results).put("scope",p.getString("scope")).put("fap",JSONObject.NULL).toString(2)+"\n")
}
