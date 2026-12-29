package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val e=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 val specs=File(args[0]).readLines().drop(1).map{it.split('\t')}.filter{it[0] in setOf("TOI431","TOI519")}
 val mode=args[1]; require(mode in setOf("EXPORT_A","CHECK_B"))
 val output=File(args[2])
 val scores=if(mode=="CHECK_B") File(args[3]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 if(mode=="CHECK_B")println("target\tarm\tB_status\tB_supported\tB_covered\tB_control\tB_repeat")
 for(r in specs){
  val j=if(mode=="EXPORT_A")0 else 1
  val f=File(r[4+j]); val sha=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
  check(sha==r[6+j])
  val p=checkNotNull(e.parseTessFitsLightCurve(f))
  check(p.headerTicId?.trim()?.toLongOrNull()==r[1].toLong() && p.sector==r[2+j].toInt() &&
   p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO" &&
   p.fluxUncertaintyStatus=="COMPLETE"&&matchesTessCadence(p.nativeCadenceSeconds,120))
  val data=e.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,preserveNativeSampling=true,hunterGroupedTrend=true)
  if(mode=="EXPORT_A"){
   File(output,r[0]+".tsv").bufferedWriter().use{out ->
    out.appendLine("btjd\tflux\terr");for(x in data)out.appendLine("${x.btjd}\t${1+x.detrendedFlux}\t${checkNotNull(x.fluxError)}")
   }
  } else {
   for(s in scores.getValue(r[0])){
    if(s[2]!="OK") continue
    check(s[3].toDouble()<data.first().btjd)
    val fit=predictSector(data,s[6].toDouble(),s[5].toDouble(),s[7].toDouble()*24,s[8].toDouble())
    println(listOf(r[0],s[1],fit.status,fit.supported,fit.covered,fit.control,HunterResiduals.passesRepeat(1,fit)).joinToString("\t"))
   }
  }
 }
}
