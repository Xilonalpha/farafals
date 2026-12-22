package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val e=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 for(r in File(args[0]).readLines().drop(1).map{it.split('\t')}) for((i,side) in listOf("A","B").withIndex()){
   val f=File(r[4+i]);check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[6+i])
   val p=checkNotNull(e.parseTessFitsLightCurve(f));check(p.headerTicId?.trim()?.toLongOrNull()==r[1].toLong() && p.sector==r[2+i].toInt() &&
       p.fluxColumnName=="PDCSAP_FLUX" && p.qualityFlagStatus=="FILTERED_QUALITY_ZERO" &&
       p.fluxUncertaintyStatus=="COMPLETE" && matchesTessCadence(p.nativeCadenceSeconds,120))
   File(args[1], "${r[0]}-$side.tsv").bufferedWriter().use{w->
     for(j in p.times.indices) w.appendLine("${checkNotNull(p.cadenceNumbers)[j]}\t${p.times[j]}\t${p.fluxes[j]}\t${checkNotNull(p.fluxErrors)[j]}")
   }
   println(listOf(r[0],side,p.totalRows,p.times.size,p.timeScaleHeader,p.fluxUnit).joinToString("\t"))
 }
}
