package com.synthesis.engine.xilon
import java.io.File
fun main(args:Array<String>){
 val dir=File(args[0]); val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]}; val e=Engine()
 fun emit(vararg a:Any?)=println(a.joinToString("\t"){it?.toString()?:"NA"})
 emit("tic","arm","nA","nB","min","max","peakP","fitP","epoch","depth","duration","SDE","Aevents","A_gate","A_veto","Bstatus","Bsupport","Bcovered","Bcontrol","B_repeat","B_veto","numerical_pass")
 for((tic,r) in rows){try{
  require(r.size==2&&r[0][2]=="A"&&r[1][2]=="B")
  fun read(x:List<String>):List<RawFitsCadence>{val c=requireNotNull(e.parseTessFitsLightCurve(File(dir,x[4]).readBytes()));require(c.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&c.sector==x[1].toInt()&&matchesTessCadence(c.nativeCadenceSeconds,120)&&c.fluxColumnName=="PDCSAP_FLUX"&&c.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&c.times.size in 1200..50000&&c.fluxErrors!=null&&c.fluxErrors.all{it.isFinite()&&it>0});return e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors).also{require(it.size in 200..3800)}}
  val a=read(r[0]);val b=read(r[1]);require(a.last().btjd<b.first().btjd)
  val max=minOf(8.0,(a.last().btjd-a.first().btjd)*.9);val z=e.runBoxLeastSquares(a,.6,max)
  val g=z.isSignificant&&z.weightingMode=="WEIGHTED_FLUX_ERR"&&z.distinctTransitEpochsCount>=3&&z.sde.isFinite()&&z.sde>=6&&z.transitDepthPpm.isFinite()&&z.transitDepthPpm in 100.0..30000.0&&z.bestPeriodDays.isFinite()&&z.bestPeriodDays in .6..8.0&&z.bestEpochBtjd.isFinite()&&z.transitDurationHours>0&&z.transitDurationHours<6*z.bestPeriodDays
  val f=z.takeIf{it.isSignificant};val aV=f?.let{e.computeOddEvenAndSecondary(a,it.bestPeriodDays,it.bestEpochBtjd,it.transitDurationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)}
  val h=f?.let{predictSector(b,it.bestEpochBtjd,it.bestPeriodDays,it.transitDurationHours,it.transitDepthPpm/1e6)};val repeat=h?.let{PlanetHunterPolicy.repeatPass(it.status,it.covered,it.supported,it.hasControlCoverage,it.control)};val bV=f?.let{e.computeOddEvenAndSecondary(b,it.bestPeriodDays,it.bestEpochBtjd,it.transitDurationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)}
  emit(tic,"INITIAL",a.size,b.size,.6,max,z.periodogram.firstOrNull()?.periodDays,f?.bestPeriodDays,f?.bestEpochBtjd,f?.transitDepthPpm,f?.transitDurationHours,z.uncensoredSde,z.distinctTransitEpochsCount,g,aV,h?.status,h?.supported,h?.covered,h?.control,repeat,bV,g&&aV==true&&repeat==true&&bV==true)
 }catch(x:Exception){emit(tic,"ERROR",x.javaClass.simpleName,x.message)}}
}
