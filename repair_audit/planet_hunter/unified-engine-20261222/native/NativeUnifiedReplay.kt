package com.synthesis.engine.xilon

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import com.synthesis.service.worker.HunterAlternativeCheckpoint
import com.synthesis.service.worker.evaluateNativeTrial
import com.synthesis.service.worker.summarizeNativeTrialEvidence
import org.json.JSONObject

fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=Engine()
 println("tic\ttrial\tperiod\tepoch\tdepth\terror\tdurationDays\tlikelihood\tsnr\tA_max\tB_status\tB_covered\tB_supported\tB_controls\tA_morphology\tB_morphology")
 for(r in manifest){
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>()
  for(i in 0..1){
   val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
   check(checksum==r[5+i])
   val p=requireNotNull(engine.parseTessFitsLightCurve(f))
   check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
   data+=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
  }
  val a=data[0];val b=data[1]
  val w=requireNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
  val search=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
  val periods=search.periodogram.map{it.periodDays}.distinct()
  val prepared=checkNotNull(AstropyBls.prepare(a))
  val root=Files.createTempDirectory("unified-native-").toFile()
  try {
   fun journal(identity:String)=HunterAlternativeCheckpoint(root,identity,1,"ASTROPY_NATIVE_REVIEW",periods)
   fun trial(period:Double)=evaluateNativeTrial(prepared,period,a,b,{}){series,p,t,d->
     val v=engine.computeOddEvenAndSecondary(series,p,t,d)
     PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
   }
   var calls=0
   val partial=journal("resumed").resume({}, {calls>=1}){calls++;trial(it)}
   check(partial.outcomes.size==1)
   val complete=journal("resumed").resume({}, {false}){calls++;trial(it)}
   check(calls==periods.size&&complete.complete)
   val uninterrupted=journal("uninterrupted").resume({}, {false},::trial)
   check(complete.outcomes.zip(uninterrupted.outcomes).all{(x,y)->x.similar(y)})
   val summary=summarizeNativeTrialEvidence(JSONObject().put("promotion",false),complete)
   val best=summary.getDouble("periodDays")
   check(!summary.getBoolean("promotion"))
   for(row in complete.outcomes){
    val f=row.getJSONObject("box")
    println(listOf(tic,row.getInt("rank"),f.getDouble("periodDays"),f.getDouble("epochBtjd"),
      f.getDouble("relativeDepth"),f.getDouble("conditionalDepthError"),f.getDouble("durationHours")/24,
      f.getDouble("logLikelihood"),f.getDouble("conditionalSnr"),f.getDouble("periodDays")==best,
      f.getString("fixedBStatus"),f.getInt("coveredB"),f.getInt("supportedB"),f.getInt("controlB"),
      f.getBoolean("A_morphologyPass"),f.getBoolean("B_morphologyPass")).joinToString("\t"))
   }
   System.err.println("TIC=$tic nA=${a.size} nB=${b.size} grid=${w.gridPoints} completed=${calls}; checkpoint equivalence verified")
  } finally {root.deleteRecursively()}
 }
}
