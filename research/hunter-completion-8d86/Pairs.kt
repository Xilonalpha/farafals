package com.synthesis.engine.xilon

import com.google.gson.GsonBuilder
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.HunterResumableTransport
import java.io.File
import java.lang.reflect.Proxy
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.*
import okhttp3.OkHttpClient

private data class Data(val times:DoubleArray,val flux:DoubleArray,val error:DoubleArray)
private val engine=TessFitsLightCurveEngine(
    Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi,
    OkHttpClient.Builder().addInterceptor { error("offline") }.build())
private fun readCurve(row:List<String>):Data {
    val bytes=File(row[3]).readBytes()
    check(HunterResumableTransport.sha(bytes)==row[2])
    val x=checkNotNull(engine.parseTessFitsLightCurve(bytes)?.measuredRows())
    check(x.headerTicId?.trim()?.toLongOrNull()==row[0].toLong() && x.sector==row[1].toInt() &&
        x.fluxColumnName=="PDCSAP_FLUX" && x.qualityFlagStatus=="FILTERED_QUALITY_ZERO" &&
        matchesTessCadence(x.nativeCadenceSeconds,120))
    val errors=checkNotNull(x.fluxErrors)
    check(errors.all{it.isFinite()&&it>0})
    return Data(x.times,x.fluxes,errors)
}
private const val P=2.317
private const val H=2.4
private fun rows(x:Data,t:Double,d:Int):List<RawFitsCadence>{
    val f=x.flux.copyOf()
    if(d>0)for(i in f.indices)if(abs(Math.IEEEremainder(x.times[i]-t,P))<=H/48)f[i]*=1-d/1e6
    val r=engine.detrendLightCurve(x.times,f,x.error,true,true)
    check(r.size>=200 && r.all{it.fluxError!=null})
    return r
}
private val json=GsonBuilder().serializeNulls().disableHtmlEscaping().create()
private fun perform(a:Data,b:Data,depth:Int,phase:Double,tic:Long,out:File,abi:List<String>){
    val truth=a.times.first()+phase*P
    val label="$tic-$depth-$phase"
    val result=File(out,"$label.json")
    if(result.exists())error("Use a fresh output directory")
    val ra=rows(a,truth,depth)
    val spanB=b.times.last()-b.times.first()
    val window=checkNotNull(HunterResiduals.periodWindow(ra.last().btjd-ra.first().btjd,spanB,1))
    val fit=checkNotNull(engine.scanBoxLeastSquares(ra,window.minimum,window.maximum,window.gridPoints,
        adaptiveRegions=true,collectShadowRegions=true))
    val input=checkNotNull(AstropyBls.prepare(ra))
    val packed=Circular.data(ra)
    val trial=fit.periodogram.map{it.periodDays}.distinct()
    check(trial.size==12 && fit.weightingMode=="WEIGHTED_FLUX_ERR")
    val candidates=(trial+P).map{p ->
        listOf(checkNotNull(input.legacyRawWordsForStatusParityV1(p)).map(Double::fromBits).toDoubleArray(),
            checkNotNull(Circular.match(packed,p)))
    }
    val blind=(0..1).map{i->trial.indices.maxBy { j->candidates[j][i][0] }}
    val rb=rows(b,truth,depth)
    check(ra.last().btjd<rb.first().btjd && rb.last().btjd-rb.first().btjd==spanB)
    fun review(period:Double,t:Double,h:Double,f:Double):Map<String,Any?>{
        val hit=if(depth==0)null else abs(period/P-1)<=.01 && abs(Math.IEEEremainder(t-truth,period))<=H/48
        val check=predictSector(rb,t,period,h,f)
        fun veto(data:List<RawFitsCadence>):Boolean{
            val r=engine.computeOddEvenAndSecondary(data,period,t,h)
            return PlanetHunterPolicy.passesVeto(r.oddEvenSigmaDiff,r.secondarySnr)
        }
        return linkedMapOf("p" to period,"t" to t,"h" to h,"depth" to f,"hit" to hit,
            "B" to check,"repeat" to HunterResiduals.passesRepeat(1,check),
            "vetoA" to veto(ra),"vetoB" to veto(rb))
    }
    val box=checkNotNull(fit.diagnosticBox)
    val cases=linkedMapOf<String,Any>("K" to review(box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm/1e6))
    for(i in 0..1)for(fixed in listOf(false,true)){
        val j=if(fixed)trial.size else blind[i]
        val m=candidates[j][i]
        cases[(if(i==0)"JNI" else "circular")+(if(fixed)"_fixed" else "")]=
            review(if(fixed)P else trial[j],ra.first().btjd+m[4],m[3]*24,m[1])
    }
    val data=linkedMapOf("label" to label,"tic" to tic,"ppm" to depth,"phase" to phase,
        "trueEpoch" to if(depth>0)truth else null,"NA" to ra.size,"NB" to rb.size,
        "abi" to abi,"prepared" to input.researchInputSha256V2 {},
        "grid" to window,"sde" to fit.uncensoredSde,"power" to fit.maximumSignalResidue,
        "nominees" to trial,"fits" to candidates,"indices" to blind,"diagnostics" to cases,
        "fullWorker" to false,"fap" to null)
    val tmp=File(out,"$label.part")
    FileOutputStream(tmp).use{it.write((json.toJson(data)+"\n").toByteArray());it.fd.sync()}
    Files.move(tmp.toPath(),result.toPath(),StandardCopyOption.ATOMIC_MOVE)
    println("DONE "+label)
}
fun main(args:Array<String>){
    val abi=listOf(args[1],args[3])
    AstropyBls.bindResearchHostLibrary(File(args[0]).canonicalFile,args[1])
    val lib=File(args[2]).canonicalFile
    check(HunterResumableTransport.sha(lib.readBytes())==args[3])
    System.load(lib.absolutePath)
    val out=File(args[4])
    val pair=File("research/hunter-completion-8d86/pairs.txt").readLines().map { it.split(" ") }.chunked(2)[args[5].toInt()]
    check(pair[0][0]==pair[1][0] && pair[0][1].toInt()<pair[1][1].toInt())
    val a=readCurve(pair[0]); val b=readCurve(pair[1])
    val tic=pair[0][0].toLong()
    for(d in listOf(0,100,250,800,3000))for(p in if(d==0)listOf(0.0) else listOf(0.0,.25)) {
        perform(a,b,d,p,tic,out,abi)
    }
}
