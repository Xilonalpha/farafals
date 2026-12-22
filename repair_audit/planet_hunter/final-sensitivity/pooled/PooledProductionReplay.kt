package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.engine.xilon.HunterCorrelatedTransitDiagnostic as O
fun main(args:Array<String>){
 println("case\tside\tmodel\tphase\tnCadences\tnWindows\tdepthPpm\tconditionalErrorPpm\tdepthOverError")
 val e=Engine()
 for(r in File(args[0]).readLines().drop(1).map{it.split('\t')}) for((i,side) in listOf("A","B").withIndex()) {
   val f=File(r[4+i]);check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[6+i]);val p=checkNotNull(e.parseTessFitsLightCurve(f));check(p.headerTicId?.trim()?.toLongOrNull()==r[1].toLong() && p.sector==r[2+i].toInt())
   val points=e.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   val entries=checkNotNull(O.fixedPhaseSensitivity(points,r[8].toDouble(),r[9].toDouble(),r[10].toDouble(),120.0/86400))
   for(x in entries) {
    val model=when(x.model) {"WHITE_REPORTED_ERRORS"->"W";"OU_REFERENCE_400_PPM_0_02_D"->"OU400";else->"OU1000"}
    println(listOf(r[0],side,model,x.phase,points.size,x.coveredWindows,x.fit?.secondaryDepth?.times(1e6),x.fit?.secondaryConditionalError?.times(1e6),x.fit?.let{it.secondaryDepth/it.secondaryConditionalError}).joinToString("\t"))
   }
 }
}
