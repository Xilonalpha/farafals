import java.io.File

/**
 * Research-only same-route Pareto reduction. Unknown is never a measured veto or
 * structural absence; no output here is a p-value. Eligibility is supplied from
 * the previously measured original gates, not inferred from vector magnitude.
 */
enum class GateDisposition { PASS, MEASURED_VETO, UNRESOLVED }
data class RoutePoint(val ordinal:Int, val values:List<Double>?, val gate:GateDisposition)
data class ScreenedFrontier(val maximal:List<RoutePoint>, val rejected:List<RoutePoint>, val unresolved:List<RoutePoint>)

private fun dominates(x: List<Double>, y: List<Double>) = x.indices.all { x[it] >= y[it] }
private fun strictlyDominates(x:List<Double>,y:List<Double>) =
    dominates(x,y) && x.indices.any { x[it]>y[it] }

fun gateAwareFrontier(points:List<RoutePoint>, dimensions:Int):ScreenedFrontier {
    require(dimensions>0 && points.map{it.ordinal}.distinct().size==points.size)
    require(points.all{it.values==null || (it.values.size==dimensions && it.values.all(Double::isFinite))})
    // Never let an ineligible or unmeasured point dominate an eligible one.
    val eligible=points.filter{it.gate==GateDisposition.PASS && it.values!=null}
    val rejected=points.filter{it.gate==GateDisposition.MEASURED_VETO}
    val unresolved=points.filter{it.gate==GateDisposition.UNRESOLVED || (it.gate==GateDisposition.PASS && it.values==null)}
    val maximal=eligible.filter{x->eligible.none{y->strictlyDominates(checkNotNull(y.values),checkNotNull(x.values))}}
    check(maximal.all{it in eligible})
    check(eligible.all{x->x in maximal || maximal.any{y->strictlyDominates(checkNotNull(y.values),checkNotNull(x.values))}})
    return ScreenedFrontier(maximal,rejected,unresolved)
}

fun main(args:Array<String>) {
    require(args.size==1)
    // Mechanical fixtures, not astronomical observations.
    val strong=RoutePoint(1,listOf(2.0,2.0),GateDisposition.MEASURED_VETO)
    val weak=RoutePoint(2,listOf(1.0,1.0),GateDisposition.PASS)
    val unknown=RoutePoint(3,listOf(3.0,3.0),GateDisposition.UNRESOLVED)
    val absent=RoutePoint(4,null,GateDisposition.PASS)
    val tie=RoutePoint(5,listOf(1.0,1.0),GateDisposition.PASS)
    val t=gateAwareFrontier(listOf(strong,weak,unknown,absent,tie),2)
    check(t.maximal.map{it.ordinal}==listOf(2,5) && t.rejected.map{it.ordinal}==listOf(1) && t.unresolved.map{it.ordinal}==listOf(3,4))
    val rows=File(args[0]).readLines().map{line->
        val s=line.split('\t');require(s.size==4 || s.size==10)
        val values=if(s.size==4){require(s[3]=="UNESTIMABLE");null}else {require(s[3]=="FINITE");s.drop(4).map(String::toDouble)}
        Triple(s[0],s[1],RoutePoint(s[2].toInt(),values,GateDisposition.PASS))
    }
    // Input group/dimension and gate flags encoded as mode:status.
    val groups=rows.groupBy{Pair(it.first,it.second.substringBefore(':'))}
    for((key,items) in groups.toSortedMap(compareBy<Pair<String,String>>{it.first}.thenBy{it.second})) {
        val points=items.map{(_,status,row)->row.copy(gate=GateDisposition.valueOf(status.substringAfter(':')))}
        val out=gateAwareFrontier(points,6)
        fun ids(p:List<RoutePoint>)=p.map{it.ordinal}.sorted().joinToString(",")
        println(listOf(key.first,key.second,ids(out.maximal),ids(out.rejected),ids(out.unresolved)).joinToString("\t"))
    }
}
