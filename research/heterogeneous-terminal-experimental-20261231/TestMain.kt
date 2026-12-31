package syntesys.research.terminal

import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import syntesys.research.terminal.HeterogeneousTerminal as H

private fun sha(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it.toInt() and 255) }
private fun fake(n: Int) = n.toString(16).padStart(64,'0')
private var tests = 0
private fun checkCase(b: Boolean) { check(b); tests++ }

fun main(args: Array<String>) {
    val p=H.Protocol("synthetic-v1","exact-build",fake(1),listOf(
        H.Scale("A",H.Direction.HIGHER,10.0,2.0,fake(2)),
        H.Scale("B",H.Direction.LOWER,100.0,10.0,fake(2))))
    val requirements=listOf(H.Requirement("a",fake(3),H.Kind.SCORE,"A",null),
        H.Requirement("b",fake(4),H.Kind.SCORE,"B",null),
        H.Requirement("skip",fake(5),H.Kind.POLICY_ACTION,null,"PREDECLARED_SKIP"))
    val r=H.Roster(H.protocolDigest(p),fake(6),fake(7),requirements)
    val digest=H.rosterDigest(r)
    fun ev(req:H.Requirement,raw:Double?)=H.Evidence(req.id,req.inputEventSha256,r.targetInputSha256,
        r.productBindingSha256,p.algorithmRevision,if(req.kind==H.Kind.SCORE)H.Status.FINITE_UNCENSORED else H.Status.TERMINAL_POLICY_ACTION,
        req.statisticId,raw,req.policyAction,fake(8))
    val e=listOf(ev(requirements[0],14.0),ev(requirements[1],70.0),ev(requirements[2],null))
    fun calc(xs:List<H.Evidence> = e, pp:H.Protocol=p, rr:H.Roster=r, d:String=digest)=H.evaluate(pp,rr,d,xs)
    fun bad(a:H.Result)=a.declaredMaximum==null && a.perStatisticMaximum.isEmpty() && !a.calibrationEligible
    val v=calc();checkCase(v.declaredMaximum==3.0 && !v.calibrationEligible && v.fapStatus=="UNAVAILABLE_NOT_ESTIMATED")
    checkCase(calc(e.reversed()).declaredMaximum==3.0)
    checkCase(calc(e+e[0]).let{it.declaredMaximum==3.0 && it.exactRetries==1})
    checkCase(bad(calc(e+e[0].copy(raw=15.0))))
    checkCase(bad(calc(e.dropLast(1))))
    checkCase(bad(calc(e+e[0].copy(id="extra"))))
    checkCase(bad(calc(listOf(e[0].copy(status=H.Status.UNAVAILABLE,raw=null),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(raw=Double.NaN),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(raw=Double.POSITIVE_INFINITY),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(statisticId="B"),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(resultSha256="bad"),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(inputEventSha256=fake(100)),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(targetInputSha256=fake(100)),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(productBindingSha256=fake(100)),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0].copy(algorithmRevision="wrong"),e[1],e[2]))))
    checkCase(bad(calc(listOf(e[0],e[1],e[2].copy(policyAction="OTHER")))))
    checkCase(bad(calc(listOf(e[0],e[1],e[2].copy(raw=0.0)))))
    checkCase(bad(calc(d=fake(100))))
    checkCase(bad(calc(pp=p.copy(scales=p.scales+p.scales[0]))))
    checkCase(bad(calc(pp=p.copy(scales=listOf(p.scales[0].copy(positiveUnit=0.0),p.scales[1])))))
    val neg=calc(listOf(e[0].copy(raw=8.0),e[1].copy(raw=120.0),e[2]))
    checkCase(neg.declaredMaximum==-1.0) // no manufactured zero
    checkCase(H.fitScale("x",H.Direction.HIGHER,listOf(1.0,2.0,5.0),fake(9))?.let{it.center==2.0 && it.positiveUnit==1.0}==true)
    checkCase(H.fitScale("x",H.Direction.HIGHER,listOf(1.0,1.0),fake(9))==null)
    checkCase(H.fitScale("x",H.Direction.HIGHER,listOf(1.0,Double.NaN),fake(9))==null)
    checkCase(H.Scale("x",H.Direction.HIGHER,-Double.MAX_VALUE,1.0,fake(9)).transformed(Double.MAX_VALUE)==null)
    checkCase(H.protocolDigest(p)==H.protocolDigest(p.copy(scales=p.scales.reversed())))
    checkCase(H.rosterDigest(r)==H.rosterDigest(r.copy(requirements=r.requirements.reversed())))
    val er=r.copy(requirements=r.requirements+H.Requirement("dense",fake(12),H.Kind.SCORE,"UNSEEN",null))
    checkCase(bad(calc(rr=er,d=H.rosterDigest(er))))
    println("SYNTHETIC_PASS\t$tests")
    if(args.isEmpty())return
    val rows=File(args[0]).readLines().filter{it.isNotBlank()}.map{it.split('\t')}
    val rr=File(args[1]).readLines().filter{it.isNotBlank()}.map{it.split('\t')}
    checkCase(rows.all{it.size==9} && rr.all{it.size==4})
    val train=rows.filter{it[0]=="1"}
    val trainingSha=sha((train.joinToString("\n"){it.joinToString("\t")}+"\n").toByteArray())
    val scales=train.groupBy{it[2]}.entries.sortedBy{it.key}.map{(sp,vv)->
        H.fitScale(sp,H.Direction.HIGHER,vv.map{it[4].toDouble()},trainingSha)?:error("Degenerate development map")
    }
    for (s in scales) println("MAP\t${s.statisticId}\t${s.center}\t${s.positiveUnit}")
    val proto=H.Protocol("RETAINED_RESEARCH_GRID_AND_NATIVE_RANKS_ONLY",rows.first()[8],sha("approved-experimental-two-species-v1".toByteArray()),scales)
    val spec=scales.map{it.statisticId}.toSet()
    for (ordinal in listOf("1","2")) {
        val x=rows.filter{it[0]==ordinal};val want=rr.filter{it[0]==ordinal}
        checkCase(x.map{it[1]}.toSet()==want.map{it[1]}.toSet() && x.map{it[1]}.distinct().size==x.size)
        val evidence=x.map{H.Evidence(it[1],it[3],it[6],it[7],it[8],H.Status.FINITE_UNCENSORED,it[2],it[4].toDouble(),null,it[5])}
        val reqs=want.map{H.Requirement(it[1],it[3],H.Kind.SCORE,it[2],null)}
        val roast=H.Roster(H.protocolDigest(proto),x.first()[6],x.first()[7],reqs)
        val all=H.evaluate(proto,roast,H.rosterDigest(roast),evidence)
        val partial=roast.copy(requirements=reqs.filter{it.statisticId in spec})
        val pe=evidence.filter{it.statisticId in spec}
        val result=H.evaluate(proto,partial,H.rosterDigest(partial),pe)
        checkCase(result.declaredMaximum!=null && !result.calibrationEligible)
        if(ordinal=="2")checkCase(all.declaredMaximum==null && all.reasons.contains("INVALID_REQUIRED_EVENT"))
        else checkCase(all.declaredMaximum==result.declaredMaximum)
        println("REAL\t$ordinal\t${x.size}\t${pe.size}\t${result.declaredMaximum}\t${all.declaredMaximum ?: "UNAVAILABLE"}\t${all.reasons.joinToString(",")}\tWHOLE_WORKER_UNAVAILABLE\tFAP_UNAVAILABLE")
    }
    println("TOTAL_CHECKS\t$tests")
}
