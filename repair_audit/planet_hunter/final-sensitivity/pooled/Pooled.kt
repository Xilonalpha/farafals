package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
import com.synthesis.engine.xilon.HunterJointTransitDiagnostic as J
import com.synthesis.engine.xilon.HunterCorrelatedTransitDiagnostic as O
fun main(args:Array<String>){
 println("case\tside\tmodel\tphase\tnCadences\tnWindows\tdepthPpm\tconditionalErrorPpm\tdepthOverError")
 val e=Engine()
 for(r in File(args[0]).readLines().drop(1).map{it.split('\t')}){
   val bound=J.FixedTransit(r[8].toDouble(),r[9].toDouble(),r[10].toDouble()/24)
   val exposure=120.0/86400
   var lastA=Double.NEGATIVE_INFINITY
   for((i,side) in listOf("A","B").withIndex()){
    val f=File(r[4+i])
    check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[6+i])
    val p=checkNotNull(e.parseTessFitsLightCurve(f))
    check(p.headerTicId?.trim()?.toLongOrNull()==r[1].toLong() && p.sector==r[2+i].toInt() &&
        p.fluxColumnName=="PDCSAP_FLUX" && p.qualityFlagStatus=="FILTERED_QUALITY_ZERO" &&
        p.fluxUncertaintyStatus=="COMPLETE" && matchesTessCadence(p.nativeCadenceSeconds,120))
    val points=e.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,preserveNativeSampling=true,hunterGroupedTrend=true)
    check(points.first().btjd > lastA)
    lastA=points.last().btjd
    val samples=points.asSequence().map{
      val sd=checkNotNull(it.fluxError);check(sd>0)
      J.Sample(it.btjd,it.detrendedFlux,1/(sd*sd))
    }
    for((model,noise) in listOf("W" to O.Noise(0.0,.02),"OU400" to O.Noise(.0004,.02),"OU1000" to O.Noise(.001,.08))){
     for(phase in listOf(0.0,.25,.5,.75)){
      val primary=if(phase==0.0)bound.copy(epoch=bound.epoch+bound.period*.5) else bound
      val target=bound.copy(epoch=bound.epoch+bound.period*phase)
      val n=points.asSequence().filter{target.exposureProfile(it.btjd,exposure)>0}.groupingBy{
        round((it.btjd-target.epoch)/target.period).toLong()}.eachCount().values.count{it>=2}
      val fit=O.fit(samples,primary,target,exposure,noise)
      println(listOf(r[0],side,model,phase,points.size,n,fit?.secondaryDepth?.times(1e6),fit?.secondaryConditionalError?.times(1e6),
       fit?.let{it.secondaryDepth/it.secondaryConditionalError}).joinToString("\t"))
     }
    }
   }
 }
}
