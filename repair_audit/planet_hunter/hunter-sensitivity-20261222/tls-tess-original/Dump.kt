package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
fun main(args:Array<String>){
 val side=args[0]; val engine=Engine(); val receipts=File("$side-receipts.tsv").readLines().map{it.split('\t')}.groupBy{it[0]}; val noms=if(side=="B")File("nominees.tsv").readLines().filter{it.isNotBlank()}.map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 fun load(r:List<String>):List<RawFitsCadence>{
  val file=File("fits",r[3]); check(r.size==7); val sha=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}; check(sha==r[4]);
  val parsed=requireNotNull(engine.parseTessFitsLightCurve(file)); val p=requireNotNull(parsed.measuredRows()); check(p.headerTicId?.trim()?.toLongOrNull()==r[0].toLong()&&p.sector==r[2].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null)
  return engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
 }
 for((tic,rr) in receipts){
  check(side=="A" && rr.size==2)
  val rows=rr.flatMap(::load); check(rows.zipWithNext().all { (x,y) -> x.btjd < y.btjd })
  val old=File("nominees.tsv").readLines().map { it.split('\t') }.single{it[0]==tic&&it[1]=="2"}
  File("A","$tic.tsv").printWriter().use{w->rows.forEach{w.println("${it.btjd}\t${it.detrendedFlux}\t${it.fluxError}")}}
  println(listOf(tic,rows.size,0,old[5],old[6],old[7]).joinToString("\t"))
 }
}
