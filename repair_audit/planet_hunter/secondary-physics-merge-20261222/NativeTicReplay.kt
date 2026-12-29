package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import java.nio.ByteBuffer
fun main(args:Array<String>){
 val e=Engine();val table=requireNotNull(e.parseTessFitsLightCurve(File(args[0]).readBytes()))
 val rows=e.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,preserveNativeSampling=true)
 val digest=MessageDigest.getInstance("SHA-256");rows.forEach{r->digest.update(ByteBuffer.allocate(32).putDouble(r.btjd).putDouble(r.rawFlux).putDouble(r.detrendedFlux).putDouble(r.fluxError?:Double.NaN).array())};println("rowsSha="+digest.digest().joinToString(""){ "%02x".format(it) })
 if(args.size>1)File(args[1]).printWriter().use{w->rows.forEach{r->w.println(listOf(r.btjd,r.rawFlux,r.detrendedFlux,r.fluxError).joinToString("\t"))}}
 val x=e.runBoxLeastSquares(rows,.5,minOf(30.0,.9*(rows.last().btjd-rows.first().btjd)))
 println("P=${x.bestPeriodDays} T0=${x.bestEpochBtjd} depth=${x.transitDepthPpm} SDE=${x.sde} count=${x.distinctTransitEpochsCount} status=${x.detectionStatus} native=${rows.size}")
}
