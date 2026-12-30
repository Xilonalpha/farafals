/** Research replay only: exact reported decimal mass, not calibrated posterior. */
import java.io.File
import java.math.BigDecimal
import java.security.MessageDigest
val zero=BigDecimal.ZERO
val one=BigDecimal.ONE
val good=setOf("TP","PTP","DTP")
val near=setOf("NTP","NEB","NEBx2P")
val bound=setOf("STP","SEB","SEBx2P")
val back=setOf("BTP","BEB","BEBx2P")
val target=setOf("EB","EBx2P","PEB","PEBx2P","DEB","DEBx2P")
val all=good+near+bound+back+target
fun parseTable(file:File):Map<String,Map<String,String>>{
    val pattern=Regex("""^\s*(\d+)-\s*(\d+)\s+(\S+)\s+\S+\s+(\S+)""")
    val lines=file.readLines()
    val columns=lines.mapNotNull{pattern.find(it)?.let{m->Triple(m.groupValues[1].toInt()-1,m.groupValues[2].toInt(),m.groupValues[4])}}
    require(columns.map{it.third}.toSet().size==columns.size)
    val rows=lines.filter{it.startsWith("TOI-")}.map{l->columns.associate{(a,b,k)->k to l.padEnd(b).substring(a,b).trim()}}
    require(rows.map{it.getValue("TOI")}.toSet().size==rows.size)
    return rows.associateBy{it.getValue("TOI")}
}
fun mass(r:Map<String,String>, group:Set<String>,tag:String):BigDecimal=
    group.fold(zero){a,j->a+(r.getValue(j+tag).takeIf{it.isNotBlank()}?.toBigDecimal()?:zero)}
fun main(args:Array<String>){
    require(args.size==1)
    val p=File(args[0]);val a=parseTable(File(p,"table8.txt"));val cc=parseTable(File(p,"table2.txt"))
    require(a.size==80&&cc.size==68&&all.size==18)
    val armTexts=mutableListOf<String>()
    var arms=0;var badComplement=0;var errorExceeds=0;var withPass=0;var noFail=0;var labelAgree=0
    var sums=mapOf("FPP" to zero,"bound_secondary" to zero,"background" to zero,"nearby" to zero,"target_EB" to zero)
    val groups=mapOf("FPP" to (all-good),"bound_secondary" to bound,"background" to back,"nearby" to near,"target_EB" to target)
    for((id,r)in a){
        val tags=if(r.getValue("HasCC")=="1")listOf("withCC","noCC")else listOf("withCC")
        for(tag in tags){
            val f=mass(r,all-good,tag);val n=mass(r,near,tag)
            require(n>=zero&&f>=n)
            val c=one-mass(r,good,tag)
            arms++
            if(c<=zero&&f>zero)badComplement++
            if((c-f).abs()>f)errorExceeds++
            if(tag=="withCC"&&f<BigDecimal("0.015"))withPass++
            if(tag=="noCC"&&f>=BigDecimal("0.015"))noFail++
            armTexts.add(listOf(id,tag,f.stripTrailingZeros().toPlainString(),n.stripTrailingZeros().toPlainString(),mass(r,all,tag).stripTrailingZeros().toPlainString()).joinToString("\t"))
        }
        if(id in cc){
            val declared=cc.getValue(id).getValue("CC-Dep")=="Y"
            val f=mass(r,all-good,"noCC")
            if((f>=BigDecimal("0.015"))==declared)labelAgree++
            if(declared)sums=sums.mapValues{(k,v)->v+mass(r,groups.getValue(k),"noCC")-mass(r,groups.getValue(k),"withCC")}
        }
    }
    println(listOf(arms,badComplement,errorExceeds,withPass,noFail,labelAgree).joinToString("\t"))
    sums.toSortedMap().forEach{(k,v)->println("$k\t"+v.stripTrailingZeros().toPlainString())}
    val bytes=(armTexts.sorted().joinToString("\n")+"\n").toByteArray(Charsets.UTF_8)
    println("ARM_SHA256\t"+MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) })
}
