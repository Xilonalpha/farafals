package com.synthesis.engine.xilon
import java.io.File
fun main(args:Array<String>){
 val e=Engine()
 val rows=File(args[0]).readLines().map{val x=it.split('\t');RawFitsCadence(x[0].toDouble(),x[1].toDouble(),x[2].toDouble(),x[3].toDoubleOrNull())}
 val fit=e.runBoxLeastSquares(rows,.5,minOf(30.0,.9*(rows.last().btjd-rows.first().btjd)))
 println("P=${fit.bestPeriodDays} T0=${fit.bestEpochBtjd} depth=${fit.transitDepthPpm} SDE=${fit.sde} count=${fit.distinctTransitEpochsCount} status=${fit.detectionStatus} native=${rows.size}")
}
