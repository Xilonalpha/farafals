package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val gates=File(args[2]).readLines().drop(1).map{it.split('\t')}.filter{it[2]=="ORIGINAL"&&it[10]=="true"}
 val engine=Engine()
 println("tic\tband\tP\tT0\tshape\tBsector\tCsector\tBcovered\tBsupport\tBcontrols\tCcovered\tCsupport\tCcontrols\tBdepthPpm\tCdepthPpm\tBerrorPpm\tCerrorPpm\tstackDepthPpm\tstackErrorUpperPpm\tBdeltaLogL\tCdeltaLogL")
 for(r in rows) {
   val selected=gates.filter{it[0]==r[0]}; if(selected.isEmpty()) continue
   val data=listOf(Triple(r[1],r[3],r[5]),Triple(r[2],r[4],r[6]),Triple(r[7],r[8],r[9])).map{(sector,file,sha)->
      val f=File(args[0],file); check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==sha)
      val p=requireNotNull(engine.parseTessFitsLightCurve(f));check(p.headerTicId?.trim()?.toLongOrNull()==r[0].toLong()&&p.sector==sector.toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
      engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   }
   for(g in selected) {
     val period=g[3].toDouble();val epoch=g[4].toDouble();val hours=g[5].toDouble();val depth=g[6].toDouble()/1e6;val exp=120.0/86400
     val est=HunterNoiseEstimator.estimate(data[0],period,epoch,hours/24,exp)?:continue
     val shapes=HunterConditionalReview.shapes(period,epoch,hours,depth)
     val shift=HunterSecondaryModelShift.evaluate(data[0],data[1],epoch,period,hours)?.discovery?.phase?:.5
     val bs=HunterConditionalReview.fit(data[1],shapes,est.noise,exp,shift)
     val cs=HunterConditionalReview.fit(data[2],shapes,est.noise,exp,shift)
     val br=predictSector(data[1],epoch,period,hours,depth);val cr=predictSector(data[2],epoch,period,hours,depth)
     fun delta(x:List<RawFitsCadence>):Double? { val ll=HunterNoiseEstimator.evaluate(x,period,epoch,hours/24,exp,est.noise); val w=HunterNoiseEstimator.evaluate(x,period,epoch,hours/24,exp,est.whiteNoise);return if(ll!=null&&w!=null)ll-w else null }
     val bd=delta(data[1]);val cd=delta(data[2])
     for((b,c) in bs.zip(cs)){
       val bf=b.primarySecondary;val cf=c.primarySecondary
       val stack=if(bf!=null&&cf!=null)HunterHeldoutStack.combine(listOf(HunterHeldoutStack.Measurement(r[2].toInt(),bf.primaryDepth,bf.primaryConditionalError),HunterHeldoutStack.Measurement(r[7].toInt(),cf.primaryDepth,cf.primaryConditionalError))) else null
       println(listOf(r[0],g[1],period,epoch,b.shape,r[2],r[7],br.covered,br.supported,br.control,cr.covered,cr.supported,cr.control,bf?.primaryDepth?.times(1e6),cf?.primaryDepth?.times(1e6),bf?.primaryConditionalError?.times(1e6),cf?.primaryConditionalError?.times(1e6),stack?.depth?.times(1e6),stack?.covarianceAgnosticConditionalErrorUpperBound?.times(1e6),bd,cd).joinToString("\t"))
     }
   }
 }
}
