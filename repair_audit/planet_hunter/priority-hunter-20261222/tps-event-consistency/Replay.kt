package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

fun main(args:Array<String>){
 val repo=File(args[0]); val data=File(args[1]); val extra=File(args[2])
 val source=File(repo,"repair_audit/planet_hunter/independent-astropy-grid-20261222")
 val e=Engine()
 val period=1.0; val epoch=.5; val duration=.16; val exposure=.04
 val model=HunterJointTransitDiagnostic.FixedTransit(period,epoch,duration)
 println("synthetic\tcase\trows\tevents\tdepth\terr\tZ\tQ\tdof")
 for(isUnequal in listOf(false,true)){
  val rows=(0..179).filter{it !in 41..48}.map{ i ->
   val t=i*.035 + .001*sin(i.toDouble())
   val cycle=floor((t-epoch)/period+.5).toInt()
   val depth=if(isUnequal) .0015+.0005*cycle else .002
   val p=model.exposureProfile(t,exposure)
   val error=.0002+.0001*(i%5)/4
   RawFitsCadence(t,1.0,.0001+.00001*t-depth*p,error)
  }
  val noise=HunterCorrelatedTransitDiagnostic.Noise(.0003,.08,.00012)
  val result=checkNotNull(HunterEventConsistency.fit(rows,model,exposure,noise))
  if(!isUnequal){check(abs(result.conditionalDepth-.002)<1e-12);check(result.consistencyQ<1e-12)}
  else check(result.consistencyQ>1)
  println(listOf("SYNTHETIC",isUnequal,rows.size,result.events,result.conditionalDepth,result.conditionalDepthError,result.matchedContrast,result.consistencyQ,result.nominalConsistencyDof).joinToString("\t"))
 }
 println("cohort\ttic\tclass\tref\tperiod\tknownMatch\tArows\tBrows\tBstatus\tBsupport\tBcovered\tBcontrol\tA_veto\tB_veto\tthird_alias\tboundary\tmode\tphase\tE\tdepthPpm\terrPpm\tZ\tQ\tdof\tQperDOF\tminN\tmaxN")
 for(cohort in listOf("base","historical","fresh","weak")){
  val folder=if(cohort=="base")source else File(source,cohort)
  val manifest=File(folder,"manifest.tsv").readLines().drop(1).map{it.split('\t')}
  val nominees=File(folder,"nominees.tsv").readLines().drop(1).map{it.split('\t')}.filter{it[1] in listOf("KOTLIN","HISTORICAL_FROZEN_WINNER")}.associateBy{it[0]}
  for(r in manifest){
   val tic=r[0];val cls=r.last();val ref=r[r.size-2].toDoubleOrNull()
   val nom=nominees[tic] ?: continue
   try{
    val all=(0..1).map{i->
     val f=listOf(File(data,r[i+3]),File(extra,r[i+3])).firstOrNull{it.exists()}?:error("MISSING_FITS")
     check( MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[i+5])
     val parsed=requireNotNull(e.parseTessFitsLightCurve(f.readBytes()))
     check(parsed.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&parsed.sector==r[1+i].toInt()&&matchesTessCadence(parsed.nativeCadenceSeconds,120)&&parsed.fluxColumnName=="PDCSAP_FLUX"&&parsed.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
     e.detrendLightCurve(parsed.times,parsed.fluxes,parsed.fluxErrors,true,true)
    }
    val(a,b)=all
    check(a.last().btjd < b.first().btjd)
    val p=nom[2].toDouble();val t=nom[3].toDouble();val d=nom[4].toDouble();val depth=nom[5].toDouble()
    val exp=120.0/86400
    val est=HunterNoiseEstimator.estimate(a,p,t,d,exp)?:error("A_NOISE_UNAVAILABLE")
    val held=predictSector(b,t,p,d*24,depth)
    val av=e.computeOddEvenAndSecondary(a,p,t,d*24);val bv=e.computeOddEvenAndSecondary(b,p,t,d*24)
    val common=listOf(cohort,tic,cls,ref,p,ref?.let{abs(p/it-1)<.01},a.size,b.size,held.status,held.supported,held.covered,held.control,
      PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr),
      thirdAliasConflict(a,b,t,p,d*24,depth,1),est.boundary)
    for((mode,noise) in listOf("A_OU" to est.noise,"A_WHITE" to est.whiteNoise)) for(phase in listOf(0.0,.25,.5,.75)){
      val profile=HunterJointTransitDiagnostic.FixedTransit(p,t+phase*p,d)
      val f=HunterEventConsistency.fit(b,profile,exp,noise)
      if(mode=="A_OU" && phase==0.0 && f!=null){
        val injection=.0002
        val injected=b.map{r->r.copy(detrendedFlux=r.detrendedFlux-injection*profile.exposureProfile(r.btjd,exp))}
        val changed=checkNotNull(HunterEventConsistency.fit(injected,profile,exp,noise))
        check(abs(changed.conditionalDepth-f.conditionalDepth-injection)<1e-10)
        check(abs(changed.consistencyQ-f.consistencyQ)<1e-7*maxOf(1.0,f.consistencyQ))
        System.err.println(listOf("ARTIFICIAL_REAL_BACKGROUND_COMMON",cohort,tic,injection,changed.conditionalDepth-f.conditionalDepth,changed.consistencyQ-f.consistencyQ).joinToString("\t"))
      }
      println((common+listOf(mode,phase,f?.events,f?.conditionalDepth?.times(1e6),f?.conditionalDepthError?.times(1e6),f?.matchedContrast,f?.consistencyQ,f?.nominalConsistencyDof,f?.let{it.consistencyQ/it.nominalConsistencyDof},f?.minEventRows,f?.maxEventRows)).joinToString("\t"))
    }
   }catch(x:Exception){System.err.println("UNAVAILABLE\t$cohort\t$tic\t${x.message}")}
  }
 }
}
