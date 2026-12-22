package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** Conditional A-only fit pilot using the already verified circular transit
 * template. No fitted impact confidence, no B retiming, no new promotion. */
fun main(args:Array<String>){
 val base=File(args[0]); val dirs=listOf(File(args[1]),File(args[2]))
 val manifests=dirs.map{it.readLines().drop(1).map{r->r.split('\t')}}.flatten().associateBy{it[0]}
 val stars=File(args[3]).readLines().drop(1).associate{val s=it.split('\t');s[0] to s}
 val gates=listOf(File(args[4]),File(args[5])).flatMap{it.readLines().drop(1).map{r->r.split('\t')}}.associateBy{it[0]}
 val engine=Engine()
 println("tic\tshape\tAonlyTrials\tP\tT0\tBLSdurationHours\taOverRConditional\tAlogL_null\tAlogL_best\tAlogL_best_b_ge_095\tAlogL_best_b_lt_095\tAfitRadiusRatio\tAfitImpact\tAfitContactHours\tBLogL_null\tBLogL_frozenA")
 for(tic in listOf("424865156","229510866","362259855","178284729")){
   val r=manifests.getValue(tic); val g=gates.getValue(tic)
   val data=(0..1).map{i->
     val f=File(base,r[3+i]);check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[5+i])
     val p=requireNotNull(engine.parseTessFitsLightCurve(f));check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
     engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   }
   val p=g[1].toDouble();val t=g[2].toDouble();val dur=g[3].toDouble()/24;val depth=g[4].toDouble()/1e6
   val s=stars.getValue(tic);val star=HunterOccultationPhysics.Star(s[2].toDouble(),s[4].toDouble(),s[6].toDouble())
   // Nominal a/R from independent MAST TIC mass/radius and A-only period.
   val ar=Math.cbrt(1.3271244e20*star.mass*(p*86400/(2*PI)).pow(2))/(star.radius*6.957e8)
   val exp=120.0/86400
   val est=HunterNoiseEstimator.estimate(data[0],p,t,dur,exp)?:continue
   fun likelihood(rows:List<RawFitsCadence>,model:HunterPhysicalTransitProfile?):Double?{
     val points=rows.map{v->HunterNoiseEstimator.Point(v.btjd,v.detrendedFlux+
         (if(model!=null)model.radiusRatio*model.radiusRatio*model.exposureProfile(v.btjd,exp) else 0.0),v.fluxError!!)}
     return HunterNoiseEstimator.profileLogLikelihood(points,est.noise)
   }
   val nullA=likelihood(data[0],null) ?:continue
   val nullB=likelihood(data[1],null) ?:continue
   for((name,ld) in listOf("UNIFORM" to (0.0 to 0.0),"CONDITIONAL_QUADRATIC" to (.3 to .2))){
     var trials=0;var best=Double.NEGATIVE_INFINITY;var low=Double.NEGATIVE_INFINITY;var high=Double.NEGATIVE_INFINITY
     var bestModel:HunterPhysicalTransitProfile?=null
     for(q in listOf(.75,.875,1.0,1.125,1.25,1.375,1.5,1.75,2.0).map{sqrt(depth)*it})for(b in (0..11).map{it*.1}){
       if(q<=0||q>=1||b>=1+q||ar<=1+q)continue
       val v=((1+q)*(1+q)-b*b)/(ar*ar-b*b)
       if(!v.isFinite()||v<=0||v>=1)continue
       val duration=p/PI*asin(sqrt(v))
       val model=HunterPhysicalTransitProfile.fromGeometry(p,t,duration,q,b,ld.first,ld.second)?:continue
       val score=likelihood(data[0],model)?:continue
       trials++
       if(b<.95)low=max(low,score)else high=max(high,score)
       if(score>best){best=score;bestModel=model}
     }
     val m=bestModel?:continue
     val bval=likelihood(data[1],m)
     println(listOf(tic,name,trials,p,t,dur*24,ar,nullA,best,high.takeIf{it.isFinite()},low.takeIf{it.isFinite()},m.radiusRatio,m.impactParameter,m.durationDays*24,nullB,bval).joinToString("\t"))
   }
 }
}
