package com.synthesis.engine.xilon
fun main(args:Array<String>){
    val rows=generateSequence(::readLine).map { line -> line.split('\t').map(String::toDouble) }.toList()
    val result=checkNotNull(HunterFixedBoxHarmonicReview.fit(DoubleArray(rows.size){rows[it][0]},DoubleArray(rows.size){rows[it][1]},DoubleArray(rows.size){rows[it][2]},args[0].toDouble(),args[1].toDouble(),args[2].toDouble()))
    println(listOf(result.rows,result.inTransitRows,result.boxDepthPpm,result.boxConditionalWhiteErrorPpm,result.harmonicAmplitudePpm,result.harmonicMinusBoxWhiteLogLikelihood).joinToString("\t"))
}
