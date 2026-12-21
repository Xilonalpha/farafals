package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>){
 val engine=Engine()
 val raw=File(args[0]); val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}
 for (case in listOf("LHS 3844 b","pi Men c","Kepler-785 b")) {
  val pairs=rows.filter{it[0]==case && it[3]==(if(case.startsWith("Kepler")) "120" else "20")}
  val native=!case.startsWith("Kepler")
  val (a,b)=pairs.map{x->
   val h=checkNotNull(engine.parseTessFitsLightCurve(File(raw,x[10]).readBytes()))
   engine.detrendLightCurve(h.times,h.fluxes,h.fluxErrors,preserveNativeSampling=native)
  }
  val known=pairs[0]
  val w=checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1,shortBand=case.startsWith("LHS")))
  val fit=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
  if(!fit.isSignificant){println("$case no fitted peak");continue}
  val p=known[4].toDouble();val ep=known[5].toDouble();val duration=known[6].toDouble();val depth=known[7].toDouble()/1e6
  val tArchive=ep+round((a[a.size/2].btjd-ep)/p)*p
  val tBlind=fit.bestEpochBtjd+round((tArchive-fit.bestEpochBtjd)/fit.bestPeriodDays)*fit.bestPeriodDays
  val pBlind=fit.bestPeriodDays;val dBlind=fit.transitDurationHours;val zBlind=fit.transitDepthPpm/1e6
  println("$case archive period=$p, blind=$pBlind, anchor offset min=${(tBlind-tArchive)*1440}, durations h=$duration/$dBlind depths=$depth/$zBlind")
  if(abs(pBlind/p-1)>.05){ println("no parameter swap for mismatched period");continue }
  for ((label,tuple) in listOf("blind" to listOf(tBlind,pBlind,dBlind,zBlind),
     "epoch_only" to listOf(tArchive,pBlind,dBlind,zBlind),"period_only" to listOf(tBlind,p,dBlind,zBlind),
     "shape_only" to listOf(tBlind,pBlind,duration,depth),"ephemeris_only" to listOf(tArchive,p,dBlind,zBlind),
     "archive" to listOf(tArchive,p,duration,depth))) {
    val h=predictSector(b,tuple[0],tuple[1],tuple[2],tuple[3]);
    println("$label ${h.supported}/${h.covered} ${h.status} ${h.control}")
  }
 }
}
