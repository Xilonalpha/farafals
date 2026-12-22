package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 println("tic\tband\tsearchTrend\tperiod\tepoch\tdurationHours\tdepthPpm\tsde\tstatus\tcountA\tAqualified\tAoddEven\tAsecondary\tBoddEven\tBsecondary\tApass\tBpass\tBsupport\tBcovered\tBcontrols\tBrepeat\tfullNumeric\taltApass\taltBpass\taltBsupport\taltBcovered\taltBcontrols\taltBrepeat\tdualTrendReview")
 val evidence=File(args[2]).printWriter()
 evidence.println("tic\tband\tsearchTrend\tArows\tAamplitudePpm\tAtauDays\tAjitterPpm\tAwhiteJitterPpm\tAlogLR\tBlogLR\tboundary\tshape\tBdepthPpm\tBdepthErrorPpm\tBsecondaryPpm\tBsecondaryErrorPpm\tBevenPpm\tBoddPpm\tBdifferenceErrorPpm")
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
   data+=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   alt+=HunterReferenceTrend.flatten(p.times,p.fluxes,p.fluxErrors)
  }
  if(!admissible||data[0].isEmpty()||data[1].isEmpty())continue
  val a=data[0];val b=data[1]
  val aSpan=a.last().btjd-a.first().btjd;val bSpan=b.last().btjd-b.first().btjd
  for((band,window) in listOf("STANDARD" to HunterResiduals.periodWindow(aSpan,bSpan,1),"SHORT" to HunterResiduals.periodWindow(aSpan,bSpan,1,true),"ULTRA" to HunterResiduals.ultraWindow(aSpan,bSpan,1))){
   if(window==null)continue
   for((trend,searchA) in listOf("ORIGINAL" to a,"ALTERNATE" to alt[0])){
    if(searchA==null)continue
    val result=engine.runBoxLeastSquares(searchA,window.minimum,window.maximum,window.gridPoints)
    val box=result.diagnosticBox?:continue
    val qa=result.isSignificant&&result.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount)&&result.sde.isFinite()&&result.sde>=HunterResiduals.minimumSde(1)&&HunterResiduals.depthGate(result.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&result.bestPeriodDays in window.minimum..window.maximum&&result.bestEpochBtjd.isFinite()&&result.transitDurationHours>0&&result.transitDurationHours<6*result.bestPeriodDays
    fun stat(points:List<RawFitsCadence>)=engine.computeOddEvenAndSecondary(points,box.periodDays,box.epochBtjd,box.durationHours)
    fun veto(points:List<RawFitsCadence>):Boolean{
       val v=stat(points); return PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
    }
    val av=stat(a);val bv=stat(b)
    val hold=predictSector(b,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
    val va=veto(a);val vb=veto(b);val repeat=HunterResiduals.passesRepeat(1,hold)
    val review=if(alt[0]!=null&&alt[1]!=null)HunterCrossTrendReview.evaluate(a,b,alt[0]!!,alt[1]!!,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,::veto)else null
    val ab=review?.alternate?.holdout
    println(listOf(tic,band,trend,box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm,result.uncensoredSde,result.detectionStatus,result.distinctTransitEpochsCount,qa,av.oddEvenSigmaDiff,av.secondarySnr,bv.oddEvenSigmaDiff,bv.secondarySnr,va,vb,hold.supported,hold.covered,hold.control,repeat,qa&&va&&vb&&repeat,review?.alternate?.aMorphology,review?.alternate?.bMorphology,ab?.supported,ab?.covered,ab?.control,ab?.let{HunterResiduals.passesRepeat(1,it)},qa&&review?.corroboratedReview==true).joinToString("\t"))
    if(qa && trend=="ORIGINAL"){
      val period=box.periodDays; val epoch=box.epochBtjd; val dur=box.durationHours/24;val exp=120.0/86400
      val est=HunterNoiseEstimator.estimate(a,period,epoch,dur,exp)?:continue
      val ll=HunterNoiseEstimator.evaluate(b,period,epoch,dur,exp,est.noise)
      val wl=HunterNoiseEstimator.evaluate(b,period,epoch,dur,exp,est.whiteNoise)
      val shift=HunterSecondaryModelShift.evaluate(a,b,epoch,period,box.durationHours)?.discovery?.phase?:.5
      val shapes=HunterConditionalReview.shapes(period,epoch,box.durationHours,box.depthPpm/1e6)
      val fits=HunterConditionalReview.fit(b,shapes,est.noise,exp,shift)
      for(f in fits) evidence.println(listOf(tic,band,trend,est.rows,est.noise.amplitude*1e6,est.noise.correlationDays,est.noise.jitter*1e6,est.whiteNoise.jitter*1e6,est.logLikelihood-est.whiteLogLikelihood,if(ll!=null&&wl!=null)ll-wl else null,est.boundary,f.shape,f.primarySecondary?.primaryDepth?.times(1e6),f.primarySecondary?.primaryConditionalError?.times(1e6),f.primarySecondary?.secondaryDepth?.times(1e6),f.primarySecondary?.secondaryConditionalError?.times(1e6),f.parity?.primaryDepth?.times(1e6),f.parity?.secondaryDepth?.times(1e6),f.parity?.depthDifferenceConditionalError?.times(1e6)).joinToString("\t"))
      evidence.flush()
    }
   }
  }
 }
 evidence.close()
}
