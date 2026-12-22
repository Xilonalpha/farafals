package com.synthesis.engine.xilon
fun main(args:Array<String>){
 val rows=generateSequence(::readLine).map { line -> line.split('\t').map(String::toDouble) }.toList()
 val result=checkNotNull(HunterSweetReview.fit(DoubleArray(rows.size){rows[it][0]},DoubleArray(rows.size){rows[it][1]},args[0].toDouble(),args[1].toDouble(),args[2].toDouble()))
 for (v in result) println(listOf(v.nominalPeriodDays,v.effectiveFitPeriodDays,v.amplitudePpm,v.residualScaleErrorPpm).joinToString("\t"))
}
