package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(){
 val engine=Engine()
 fun group(side:String)=File("$side-decoded.tsv").readLines().map { line->
   val r=line.split('\t');check(r.size==15);val p=File("fits/"+r[3]+".tsv");
   check(MessageDigest.getInstance("SHA-256").digest(p.readBytes()).joinToString(""){"%02x".format(it)}==r[12]);
   val m=p.readLines().map{it.split('\t').map(String::toDouble)};check(m.size==r[7].toInt());
   engine.detrendLightCurve(DoubleArray(m.size){m[it][0]},DoubleArray(m.size){m[it][1]},DoubleArray(m.size){m[it][2]},true,true)
 }
 val aa=group("A"); val bb=group("B"); val a=aa.flatten()
 for ((side,gg) in listOf("A" to aa,"B" to bb)) File("$side-cadences.tsv").printWriter().use{ o->gg.flatten().forEach{ o.println("${it.btjd}\t${it.detrendedFlux}\t${it.fluxError}") } }
 for((name,p,e,h) in listOf(
 listOf("TLS",15.44698873481209,-1897.9036135266244,2.917417486353897),
 listOf("BLS",15.441930879421024,-1897.887382285622,2.895362039891442))){
  for((label,b) in listOf("Q5Q6" to bb.flatten(),"Q5" to bb[0],"Q6" to bb[1])){
   val out=checkNotNull(HunterSecondaryModelShift.evaluate(a,b,e as Double,p as Double,h as Double))
   println(listOf(name,label,a.size,b.size,out.discovery,out.discovery.rankingContrast,out.validation,out.validation?.rankingContrast).joinToString("\t"))
  }
 }
}
