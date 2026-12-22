package com.synthesis.service.worker
import com.synthesis.engine.xilon.PlanetHunterPolicy
import java.io.File

/** Re-route already measured frozen A/B controls, not another blind search
 * and not a substitute for actually calling the networked Android Worker. */
fun main(args:Array<String>){
 println("cohort\ttic\tlabel\tAqualified\tA_veto_pass\tB_repeat_pass\tB_veto_pass\treconstructed_morphology_reason\tauxiliary_scope\tpromotion_changed")
 val selections=File(args[0]).readLines().drop(1).map{it.split('\t')}.associate{it[0] to it[1]}
 for((idx,path) in args.drop(1).withIndex()){
   val lines=File(path).readLines()
   val keys=lines.first().split('\t')
   for(line in lines.drop(1)){
     val r=keys.zip(line.split('\t')).toMap()
     val tic=r.getValue("tic")
     fun n(s:String)=r[s]?.toDoubleOrNull()
     val a=PlanetHunterPolicy.passesVeto(n("AoddEven"),n("Asecondary"))
     val b=PlanetHunterPolicy.passesVeto(n("BoddEven"),n("Bsecondary"))
     val q=r.getValue("Aqualified").toBooleanStrict()
     val held=r.getValue("Brepeat").toBooleanStrict()
     val reason=when{
       !q -> HunterStatus.Kind.A_BELOW_THRESHOLD
       !a -> HunterStatus.Kind.A_ECLIPSE_WARNING
       !held -> HunterStatus.Kind.B_PARTIAL
       !b -> HunterStatus.Kind.B_ECLIPSE_WARNING
       else -> HunterStatus.Kind.REVIEW_SAVED // numerical-only representation; not actual saved evidence.
     }
     val scope=HunterEclipseReviewScope.select(true,1,reason,held)
     val label=selections[tic] ?: if(tic=="424865156") "HAT-P-7 b" else if(tic=="178284729") "known EB" else "unavailable"
     println(listOf(if(idx==0)"independent" else "regression",tic,label,q,a,held,b,reason,scope,false).joinToString("\t"))
   }
 }
}
