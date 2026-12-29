package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import com.google.gson.Gson

// The only admitted training files are grouped sector A series with and without
// a signed template fitted on A. This driver has no sector B input.
fun main(args:Array<String>){
    val source=File(args.single())
    val rows=source.readLines().map{ it.split(" ") }
    val order=listOf("25155310","167549764","260371854","279090383","350843855","388104525")
    val history=listOf("s0001-s0001","s0001-s0002","s0001-s0003","s0002-s0002","s0003-s0003")
        .flatMap{ listOf("388104525-"+it+"-duration","388104525-"+it+"-full") }
    check(rows.all{it.size==5} && rows.map{it[0]}.distinct() in listOf(order,history))
    val fits=rows.groupBy{it[0]}.mapValues { (tic,table) ->
        check(table.all{it[0]==tic})
        (0..1).map{ arm ->
            val points=table.map{
                HunterNoiseEstimator.Point(it[1].toDouble(),it[3+arm].toDouble(),it[2].toDouble())
            }
            val fit=checkNotNull(HunterNoiseEstimator.fit(points){})
            check(fit.rows==points.size)
            val n=fit.noise
            listOf(n.amplitude,n.correlationDays,n.jitter,fit.logLikelihood,fit.trials,fit.boundary,fit.rows)
        }
    }
    val sha=MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString(""){"%02x".format(it)}
    println(Gson().toJson(mapOf("trainingSha256" to sha,"A" to fits)))
}
