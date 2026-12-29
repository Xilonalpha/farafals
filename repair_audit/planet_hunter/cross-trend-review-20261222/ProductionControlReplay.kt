package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 println("tic\tband\tP\tT0\tDhours\tdepthPpm\tSDE\tAqualified\tAoriginalVetoPass\tBoriginalVetoPass\tBoriginalSupported\tBoriginalCovered\tBoriginalControls\tBoriginalRepeat\tbaselinePass\tAalternateVetoPass\tBalternateVetoPass\tBalternateSupported\tBalternateCovered\tBalternateControls\tBalternateRepeat\tcorroboratedReview")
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
   val raw=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   val alternate=HunterReferenceTrend.flatten(p.times,p.fluxes,p.fluxErrors)
   data+=raw; alt+=alternate
   if(alternate!=null){
    File(args[2],"$tic-${i}.tsv").bufferedWriter().use{w->alternate.forEach{w.appendLine("${it.btjd}\t${it.detrendedFlux}\t${it.fluxError}")}}
   }
  }
  if(!admissible||data[0].isEmpty()||data[1].isEmpty())continue
  val a=data[0];val b=data[1]
  val aSpan=a.last().btjd-a.first().btjd;val bSpan=b.last().btjd-b.first().btjd
  for((band,window) in listOf("STANDARD" to HunterResiduals.periodWindow(aSpan,bSpan,1),"SHORT" to HunterResiduals.periodWindow(aSpan,bSpan,1,true),"ULTRA" to HunterResiduals.ultraWindow(aSpan,bSpan,1))){
   if(window==null)continue
   val result=engine.runBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints)
   val box=result.diagnosticBox?:continue
   val qa=result.isSignificant&&result.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount)&&result.sde.isFinite()&&result.sde>=HunterResiduals.minimumSde(1)&&HunterResiduals.depthGate(result.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&result.bestPeriodDays in window.minimum..window.maximum&&result.bestEpochBtjd.isFinite()&&result.transitDurationHours>0&&result.transitDurationHours<6*result.bestPeriodDays
   fun veto(points:List<RawFitsCadence>):Boolean{
    val v=engine.computeOddEvenAndSecondary(points,box.periodDays,box.epochBtjd,box.durationHours)
    return PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
   }
   val hold=predictSector(b,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
   val va=veto(a);val vb=veto(b);val repeat=HunterResiduals.passesRepeat(1,hold)
   val review=if(alt[0]!=null&&alt[1]!=null)HunterCrossTrendReview.evaluate(a,b,alt[0]!!,alt[1]!!,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,::veto)else null
   val ab=review?.alternate?.holdout
   println(listOf(tic,band,box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm,result.uncensoredSde,qa,va,vb,hold.supported,hold.covered,hold.control,repeat,qa&&va&&vb&&repeat,review?.alternate?.aMorphology,review?.alternate?.bMorphology,ab?.supported,ab?.covered,ab?.control,ab?.let{HunterResiduals.passesRepeat(1,it)},qa&&review?.corroboratedReview==true).joinToString("\t"))
   if(qa){
     val shift=HunterSecondaryModelShift.evaluate(a,b,box.epochBtjd,box.periodDays,box.durationHours)
     if(shift!=null)File(args[2],"shift-$tic-$band.tsv").printWriter().use{w->w.println(listOf(tic,band,shift.discovery.phase,shift.discovery.depth,shift.discovery.conditionalError,shift.validation?.depth,shift.validation?.conditionalError,shift.discovery.inside,shift.validation?.inside).joinToString("\t"))}
     if(review?.corroboratedReview==true){
       val p=HunterCrossTrendReview.physical(alt[1]!!,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,120.0/86400,shift?.discovery?.phase)
       if(p!=null)File(args[2],"physical-$tic-$band.tsv").printWriter().use{w->p.forEach{v->w.println(listOf(v.scenario,v.primarySecondary?.primaryDepth,v.primarySecondary?.secondaryDepth,v.primarySecondary?.secondaryConditionalError,v.oddEven?.primaryDepth,v.oddEven?.secondaryDepth,v.oddEven?.depthDifferenceConditionalError,v.shiftedSecondary?.secondaryDepth,v.shiftedSecondary?.secondaryConditionalError).joinToString("\t"))}}
     }
   }
  }
 }
}
