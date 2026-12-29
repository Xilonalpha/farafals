package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
data class RawFitsCadence(val btjd:Double,val rawFlux:Double,val detrendedFlux:Double,val fluxError:Double?=null)
fun main(args:Array<String>){
 for(file in args){
  val rows=File(file).readLines().map { val a=it.split('\t').map(String::toDouble); HunterNoiseEstimator.Point(a[0],a[1],a[2]) }
  val fit=checkNotNull(HunterNoiseEstimator.fit(rows))
  for((kind,n) in listOf("fit" to fit.noise,"white" to fit.whiteNoise,"fixed" to HunterCorrelatedTransitDiagnostic.Noise(.0004,.02,.0001))){
   val ll=checkNotNull(HunterNoiseEstimator.profileLogLikelihood(rows,n))
   println(listOf(file,kind,n.amplitude,n.correlationDays,n.jitter,ll,rows.size,fit.trials,fit.boundary).joinToString("\t"))
  }
 }
}
