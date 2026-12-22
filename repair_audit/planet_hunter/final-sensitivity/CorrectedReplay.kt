package com.synthesis.engine.xilon
import java.io.File
fun main(args:Array<String>){
 val dir=File(args[0]); val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]}; val e=Engine()
 fun emit(vararg a:Any?)=println(a.joinToString("\t"){it?.toString()?:"NA"})
 emit("tic","arm","nA","nB","min","max","peakP","fitP","epoch","depth","duration","SDE","Aevents","A_gate","A_veto","Bstatus","Bsupport","Bcovered","Bcontrol","B_repeat","B_veto","numerical_pass")
 for((tic,r) in rows){try{
  require(r.size==2&&r[0][2]=="A"&&r[1][2]=="B")
  fun read(x:List<String>,native:Boolean):List<RawFitsCadence>{val c=requireNotNull(e.parseTessFitsLightCurve(File(dir,x[4])));require(c.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&c.sector==x[1].toInt()&&matchesTessCadence(c.nativeCadenceSeconds,120)&&c.fluxColumnName=="PDCSAP_FLUX"&&c.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&c.fluxUncertaintyStatus=="COMPLETE"&&c.times.size in 1200..50000);return e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors,preserveNativeSampling=native,hunterGroupedTrend=native)}
  val a=read(r[0],true);val b=read(r[1],true);require(a.last().btjd<b.first().btjd)
  val aSpan=a.last().btjd-a.first().btjd;val bSpan=b.last().btjd-b.first().btjd
  fun scan(arm:String,x:List<RawFitsCadence>,y:List<RawFitsCadence>,min:Double,max:Double,grid:Int?){
   val z=e.runBoxLeastSquares(x,min,max,grid);val p=z.diagnosticBox;val f=z.takeIf{it.isSignificant};val g=z.isSignificant&&z.weightingMode=="WEIGHTED_FLUX_ERR"&&z.distinctTransitEpochsCount>=3&&z.sde.isFinite()&&z.sde>=6&&z.transitDepthPpm.isFinite()&&HunterResiduals.depthGate(z.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&z.bestPeriodDays.isFinite()&&z.bestPeriodDays in min..max&&z.bestEpochBtjd.isFinite()&&z.transitDurationHours>0&&z.transitDurationHours<6*z.bestPeriodDays
   val aV=p?.let{e.computeOddEvenAndSecondary(x,it.periodDays,it.epochBtjd,it.durationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)};val h=p?.let{predictSector(y,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6)};val repeat=h?.let{HunterResiduals.passesRepeat(1,it)};val bV=p?.let{e.computeOddEvenAndSecondary(y,it.periodDays,it.epochBtjd,it.durationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)}
   emit(tic,arm,x.size,y.size,min,max,p?.periodDays?:z.periodogram.firstOrNull()?.periodDays,f?.bestPeriodDays,p?.epochBtjd,p?.depthPpm,p?.durationHours,z.uncensoredSde,z.distinctTransitEpochsCount,g,aV,h?.status,h?.supported,h?.covered,h?.control,repeat,bV,g&&aV==true&&repeat==true&&bV==true)
  }
  val al=read(r[0],false);val bl=read(r[1],false)
  scan("CURRENT_COMMON_AGG",al,bl,.6,minOf(8.0,(al.last().btjd-al.first().btjd)*.9),null)
  scan("CURRENT_COMMON_NATIVE",a,b,.6,minOf(8.0,aSpan*.9),null)
  for((arm,w) in listOf("STANDARD" to HunterResiduals.periodWindow(aSpan,bSpan,1),"SHORT_REVIEW" to HunterResiduals.periodWindow(aSpan,bSpan,1,true),"ULTRA_REVIEW" to HunterResiduals.ultraWindow(aSpan,bSpan,1))){if(w!=null)scan(arm,a,b,w.minimum,w.maximum,w.gridPoints)}
 }catch(x:Exception){emit(tic,"ERROR",x.javaClass.simpleName,x.message)}}
}
