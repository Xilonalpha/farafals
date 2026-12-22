package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>){
 val engine=Engine()
 val m=File(args[0]).readLines().drop(1).map{it.split('\t')}
 val candidates=File(args[1]).readLines().drop(1).map{it.split('\t')}.filter{it[1]=="STANDARD"&&it[7]=="true"}
 for(r in m.filter{it[0] in listOf("39903405","178284729")}){
  val c=candidates.first{it[0]==r[0]}; val p=c[2].toDouble();val epoch=c[3].toDouble();val dur=c[4].toDouble()/24
  val raw = (0..1).map{i->
   val lc=checkNotNull(engine.parseTessFitsLightCurve(File(args[2],r[3+i])))
   check(lc.sector==r[1+i].toInt()&&lc.headerTicId?.trim()?.toLongOrNull()==r[0].toLong())
   engine.detrendLightCurve(lc.times,lc.fluxes,lc.fluxErrors,true,true)
  }
  val fit=checkNotNull(HunterNoiseEstimator.estimate(raw[0],p,epoch,dur,120.0/86400))
  val noises=listOf("fit" to fit.noise, "white" to fit.whiteNoise)
  for(i in 0..1){
   val pts=raw[i].filter{abs(Math.IEEEremainder(it.btjd-epoch,p))>(dur+120.0/86400)/2}.map{HunterNoiseEstimator.Point(it.btjd,it.detrendedFlux,it.fluxError!!)}
   val f=File(args[3],"${r[0]}-$i.tsv")
   f.printWriter().use{w->pts.forEach{w.println("${it.time}\t${it.flux}\t${it.error}")}}
   for((kind,n) in noises){
    val ll=checkNotNull(HunterNoiseEstimator.profileLogLikelihood(pts,n))
    println(listOf(f.path,kind,n.amplitude,n.correlationDays,n.jitter,ll,pts.size,fit.trials,fit.boundary).joinToString("\t"))
   }
  }
 }
}
