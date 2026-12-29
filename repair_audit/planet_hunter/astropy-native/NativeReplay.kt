package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 for(r in manifest){
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>();val alt=ArrayList<List<RawFitsCadence>?>()
  var admissible=true
  for(i in 0..1){
   val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
   check(checksum==r[5+i])
   val p=engine.parseTessFitsLightCurve(f)
   if(p==null||p.headerTicId?.trim()?.toLongOrNull()!=tic.toLong()||p.sector!=r[1+i].toInt()||!matchesTessCadence(p.nativeCadenceSeconds,120)||
      p.fluxColumnName!="PDCSAP_FLUX"||p.qualityFlagStatus!="FILTERED_QUALITY_ZERO"||p.fluxErrors==null||p.fluxErrors.any{!it.isFinite()||it<=0.0}){
      System.err.println("UNVERIFIED\t$tic\t$i");admissible=false;break
   }
   data+=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   alt+=HunterReferenceTrend.flatten(p.times,p.fluxes,p.fluxErrors)
  }
  if(!admissible||data[0].isEmpty()||data[1].isEmpty())continue
  val a=data[0];val b=data[1]
  val w=requireNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
  val search=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
  val periods=search.periodogram.map{it.periodDays}.distinct()
  val fits=AstropyBls.evaluate(a,periods)
  check(fits.isNotEmpty() && fits.size==periods.size)
  File(args[2],"$tic.tsv").printWriter().use{out->
   for(x in a)out.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}")
  }
  val best=fits.maxBy{it.likelihood}
  for(f in fits){
   val v=predictSector(b,f.epoch,f.period,f.durationDays*24,f.depth)
   println(listOf(tic,f.period,f.epoch,f.depth,f.error,f.durationDays,f.likelihood,f.snr,
      f==best,v.status,v.covered,v.supported,v.control).joinToString("\t"))
  }
 }
}
