package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>){
 val engine = TessFitsLightCurveEngine()
 fun read(name:String,sector:Int):List<RawFitsCadence>{
   val h=checkNotNull(engine.parseTessFitsLightCurve(File(name).readBytes()))
   check(h.headerTicId=="261135533" && h.sector==sector && h.fluxColumnName=="PDCSAP_FLUX")
   check(abs(checkNotNull(h.nativeCadenceSeconds)-120.0)<1.0)
   val data=engine.detrendLightCurve(h.times,h.fluxes,h.fluxErrors,preserveNativeSampling=true)
   println("FITS sector=$sector input=${h.totalRows} accepted=${h.times.size} n=${data.size} from=${data.first().btjd} to=${data.last().btjd} cadence=${h.nativeCadenceSeconds} quality=${h.qualityFlagStatus}")
   return data
 }
 val disc=read(args[0],16)
 val fit=engine.runBoxLeastSquares(disc,.2,.35,16384)
 val p=fit.bestPeriodDays; val epoch=fit.bestEpochBtjd
 val duration=fit.transitDurationHours; val d=fit.transitDepthPpm/1e6
 println("BLIND period=$p epoch=$epoch depthppm=${fit.transitDepthPpm} durationHr=$duration sde=${fit.sde} transitEpochs=${fit.distinctTransitEpochsCount} status=${fit.detectionStatus} weight=${fit.weightingMode}")
 if(!fit.isSignificant) return
 val hold=read(args[1],56)
 val a=predictSector(hold,epoch,p,duration,d)
 val b=predictSector(hold,epoch+p/2,p,duration,d)
 println("HOLDOUT $a")
 println("HALF_PHASE $b")
 val gap=hold[hold.size/2].btjd-disc[disc.size/2].btjd
 val step=p*expm1(ln(.35/.2)/16383.0)
 println("gapDays=$gap halfGridDriftMin=${(gap/p)*(step/2)*1440}")
 if(args.size>2){
   val refP=args[2].toDouble()
   println("POSTHOC periodErrorSec=${(p-refP)*86400} periodOnlyDriftMin=${(gap/refP)*(p-refP)*1440}")
 }
}
