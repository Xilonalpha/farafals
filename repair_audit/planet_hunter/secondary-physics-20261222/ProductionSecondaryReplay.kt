package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import kotlin.math.*
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val stars=File(args[2]).readLines().drop(1).associate{val s=it.split('\t');s[0] to s}
 val passband=File(args[3]).readLines().filter{it.isNotBlank()&&!it.startsWith("#")}.map{val x=it.split(',');HunterOccultationPhysics.PassbandPoint(x[0].toDouble(),x[1].toDouble())}
 val engine=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient())
 println("tic\tP\tT0\tDhours\tdepthPpm\tSDE\tAcount\tAqualified\tAoddEven\tAsecondary\tAsecDepth\tAsecError\tBoddEven\tBsecondary\tBsecDepth\tBsecError\tBcovered\tBsupport\tBcontrol\tBrepeat\tbaselinePass\tRplanetBoxEarth\tAgProxy\tTbolometricProxy\tTeq03\tTessBrightness\tTessEnvelopePpm\tDR25SubcriteriaOnly\tAOU\tAUtau\tAUjitter\tBprimaryOU\tBsecondaryOU\tBsecondaryErrorOU\tAgOU\tTessBrightnessOU\tTessEnvelopeOUppm\tAgConditionalErrorBoxLo\tAgConditionalErrorBoxHi")
 for(r in manifest){
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>()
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
  }
  if(!admissible||data[0].isEmpty()||data[1].isEmpty())continue
  val a=data[0];val b=data[1]
  val window=HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1)?:continue
  val result=engine.runBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints)
  val box=result.diagnosticBox?:continue
  val qa=result.isSignificant&&result.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount)&&result.sde.isFinite()&&result.sde>=HunterResiduals.minimumSde(1)&&HunterResiduals.depthGate(result.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&result.bestPeriodDays in window.minimum..window.maximum&&result.bestEpochBtjd.isFinite()&&result.transitDurationHours>0&&result.transitDurationHours<6*result.bestPeriodDays
  val p=box.periodDays; val t=box.epochBtjd; val dur=box.durationHours;val depth=box.depthPpm/1e6
  val av=engine.computeOddEvenAndSecondary(a,p,t,dur);val bv=engine.computeOddEvenAndSecondary(b,p,t,dur)
  val held=predictSector(b,t,p,dur,depth);val repeat=HunterResiduals.passesRepeat(1,held)
  val full=qa&&PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr)&&PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr)&&repeat
  val row=stars[tic]
  val m=row?.get(2)?.toDoubleOrNull();val rad=row?.get(4)?.toDoubleOrNull();val teff=row?.get(6)?.toDoubleOrNull()
  val star=if(m!=null&&rad!=null&&teff!=null)HunterOccultationPhysics.Star(m,rad,teff) else null
  val phys=if(star!=null&&bv.secondaryDepthPpm!=null)HunterOccultationPhysics.evaluate(p,depth,bv.secondaryDepthPpm!!/1e6,star,passband) else null
  // Published DR25 subcriteria only; impact parameter was not fitted, not declared passed.
  val partial=phys?.let{it.reflectionOnlyAlbedo in 0.0..1.0&&it.reflectionOnlyAlbedo>0&&it.reflectionOnlyAlbedo<1&&it.radiusEarth<30&&bv.secondaryDepthPpm!!<.1*box.depthPpm}
  val est=if(qa)HunterNoiseEstimator.estimate(a,p,t,dur/24,120.0/86400) else null
  val shapes=HunterConditionalReview.shapes(p,t,dur,depth)
  val fits=est?.let{HunterConditionalReview.fit(b,shapes,it.noise,120.0/86400,.5)}
  val fit=fits?.firstOrNull{it.shape=="UNIFORM_CENTRAL"}?.primarySecondary
  val phys2=if(star!=null&&fit!=null)HunterOccultationPhysics.evaluate(p,depth,fit.secondaryDepth,star,passband)else null
  val range=if(star!=null&&bv.secondaryDepthPpm!=null)HunterOccultationPhysics.albedoRange(p,depth,bv.secondaryDepthPpm!!/1e6,
     bv.secondaryErrorPpm?.div(1e6),star,row?.get(3)?.toDoubleOrNull(),row?.get(5)?.toDoubleOrNull())else null
  println(listOf(tic,p,t,dur,box.depthPpm,result.uncensoredSde,result.distinctTransitEpochsCount,qa,av.oddEvenSigmaDiff,av.secondarySnr,av.secondaryDepthPpm,av.secondaryErrorPpm,bv.oddEvenSigmaDiff,bv.secondarySnr,bv.secondaryDepthPpm,bv.secondaryErrorPpm,held.covered,held.supported,held.control,repeat,full,phys?.radiusEarth,phys?.reflectionOnlyAlbedo,phys?.bolometricTemperatureProxy,phys?.equilibriumT03,phys?.tessBlackbodyBrightnessTemperature,phys?.illustrativeTessOccultationEnvelope?.times(1e6),partial,est?.noise?.amplitude?.times(1e6),est?.noise?.correlationDays,est?.noise?.jitter?.times(1e6),fit?.primaryDepth?.times(1e6),fit?.secondaryDepth?.times(1e6),fit?.secondaryConditionalError?.times(1e6),phys2?.reflectionOnlyAlbedo,phys2?.tessBlackbodyBrightnessTemperature,phys2?.illustrativeTessOccultationEnvelope?.times(1e6),range?.lower,range?.upper).joinToString("\t"))
 }
}
