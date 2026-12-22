package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=Engine()
 println("tic\tmode\tmethod\trank\tA_max\tperiod\tepoch\tdurationHours\tdepthPpm\tA_gridSde\tA_nativeLikelihood\tA_count\tB_status\tB_covered\tB_supported\tB_controls\tB_repeat\tA_morphology\tB_morphology\tthirdAlias\tA_rows\tB_rows\tgrid")
 for(r in manifest){
  val tic=r[0]; val parsed=(0..1).map{i->
   val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
   check(checksum==r[5+i]); val p=requireNotNull(engine.parseTessFitsLightCurve(f))
   check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
   p
  }
  for(grouped in if(tic=="410153553") listOf(true,false) else listOf(true)){
   val (a,b)=parsed.map{p->engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,grouped)}
   check(a.last().btjd < b.first().btjd)
   val spanA=a.last().btjd-a.first().btjd; val spanB=b.last().btjd-b.first().btjd
   val w=checkNotNull(if(r[7].toDouble()==.2) HunterResiduals.ultraWindow(spanA,spanB,1) else HunterResiduals.periodWindow(spanA,spanB,1,shortBand=true))
   check(w.minimum==r[7].toDouble()&&w.maximum==r[8].toDouble())
   val search=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
   fun result(method:String,rank:Int,max:Boolean,p:Double,t:Double,d:Double,depth:Double,likelihood:Double?){
    val aCount=supportedEpochs(a,t,p,d,depth)
    val validation=predictSector(b,t,p,d,depth)
    val av=engine.computeOddEvenAndSecondary(a,p,t,d); val bv=engine.computeOddEvenAndSecondary(b,p,t,d)
    val aPass=PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr)
    val bPass=PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr)
    val third=thirdAliasConflict(a,b,t,p,d,depth,1)
    println(listOf(tic,if(grouped)"WORKER" else "CI_EXACT_TREND",method,rank,max,p,t,d,depth*1e6,search.uncensoredSde,likelihood,aCount,validation.status,validation.covered,validation.supported,validation.control,HunterResiduals.passesRepeat(1,validation),aPass,bPass,third,a.size,b.size,w.gridPoints).joinToString("\t"))
   }
   search.diagnosticBox?.let{result("KOTLIN",0,true,it.periodDays,it.epochBtjd,it.durationHours,it.depthPpm/1e6,null)}
   val prepared=checkNotNull(AstropyBls.prepare(a))
   val periods=search.periodogram.map{it.periodDays}.distinct()
   val fits=periods.mapIndexedNotNull{i,p->prepared.fit(p)?.let{i+1 to it}}
   val best=fits.maxByOrNull{it.second.likelihood}
   for((i,fit) in fits) result("ASTROPY",i,i==best?.first,fit.period,fit.epoch,fit.durationDays*24,fit.depth,fit.likelihood)
   System.err.println("TIC=$tic grouped=$grouped nA=${a.size} nB=${b.size} grid=${w.gridPoints} nativeFits=${fits.size}/${periods.size}")
  }
 }
}
