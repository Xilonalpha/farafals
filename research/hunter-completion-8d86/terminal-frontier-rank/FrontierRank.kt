import java.security.MessageDigest
import java.nio.charset.StandardCharsets

// Isolated research mathematics only; no production API or probability output.
private const val SCOPE = "SYNTHETIC_EXACT_ORBIT_MECHANICS"
private sealed interface Lane {
    data object Absent : Lane
    data object Unresolved : Lane
    data class Finite(val points: List<List<Double>>) : Lane
}
private data class Ranks(val minima: List<Int>, val ranks: List<Int>)
private fun dominates(x: List<Double>, y: List<Double>) = x.indices.all { x[it] >= y[it] }
private fun reduce(points: List<List<Double>>) = points.filter { x -> points.none { y -> dominates(y,x) && y.indices.any { y[it] > x[it] } } }
private fun fail(code: String): Nothing = throw IllegalArgumentException(code)
private fun rank(rows: List<List<Lane>>, dims: List<Int>, scope: String): Ranks {
    if (scope != SCOPE) fail("ASTRONOMICAL_ORBIT_NOT_CERTIFIED")
    if (dims.isEmpty() || dims.any { it <= 0 } || rows.size < 2 || rows.any { it.size != dims.size }) fail("INCOMPLETE_LANES")
    for (row in rows) for ((l,lane) in row.withIndex()) when(lane) {
        Lane.Absent -> Unit
        Lane.Unresolved -> fail("UNRESOLVED_LANE")
        is Lane.Finite -> {
            if (lane.points.isEmpty()) fail("UNRESOLVED_LANE")
            if (lane.points.any { it.size != dims[l] || it.any { x -> !x.isFinite() } }) fail("INVALID_ROUTE_VECTOR")
        }
    }
    if (rows.all { row -> row.all { it == Lane.Absent } }) fail("NO_FINITE_LANES")
    val m=rows.size
    val minima=rows.map { row ->
        var minimum=m
        for ((l,lane) in row.withIndex()) if (lane is Lane.Finite) for (x in lane.points) {
            val hits=rows.count { other -> (other[l] as? Lane.Finite)?.points?.any { y -> dominates(y,x) } ?: false }
            check(hits in 1..m);minimum=minOf(minimum,hits)
        }
        minimum
    }
    return Ranks(minima,minima.map { v -> minima.count { it <= v } })
}
private fun f(vararg p: List<Double>)=Lane.Finite(p.toList())
private fun words(n:Int): List<Int> = List(6){ i -> (n shr (2*(5-i))) and 3 }
fun main() {
    val digest=MessageDigest.getInstance("SHA-256")
    val c=listOf(Lane.Absent,f(listOf(0.0,1.0)),f(listOf(1.0,0.0)),f(listOf(0.0,1.0),listOf(1.0,0.0)))
    val perms=listOf(listOf(0,1,2),listOf(0,2,1),listOf(1,0,2),listOf(1,2,0),listOf(2,0,1),listOf(2,1,0))
    val sc=listOf(Lane.Absent,f(listOf(0.0)),f(listOf(1.0)),f(listOf(2.0)))
    var tested=0;var pc=0;var dc=0;var sp=0;var rejected=0
    fun rows(ix: List<Int>, choices: List<Lane>)=ix.chunked(2).map { r -> r.map { choices[it] } }
    for (n in 0 until 4096) {
        val ix=words(n);val row=rows(ix,c)
        if(n==0){try{rank(row,listOf(2,2),SCOPE);error("should reject")}catch(e:IllegalArgumentException){check(e.message=="NO_FINITE_LANES");rejected++};continue}
        val rr=rank(row,listOf(2,2),SCOPE);tested++
        for(k in 1..3)check(rr.ranks.count { it<=k }<=k)
        digest.update((ix.joinToString(",")+"|"+rr.minima.joinToString(",")+"|"+rr.ranks.joinToString(",")+"\n").toByteArray(StandardCharsets.UTF_8))
        for (p in perms) {
            val t=rank(p.map { row[it] },listOf(2,2),SCOPE)
            check(t.minima==p.map{rr.minima[it]} && t.ranks==p.map{rr.ranks[it]});pc++
        }
        val ex=row.map { v -> v.map { l -> if(l is Lane.Finite) Lane.Finite(l.points+listOf(listOf(-1.0,-1.0))) else l } }
        val re=ex.map { v -> v.map { l -> if(l is Lane.Finite) Lane.Finite(reduce(l.points)) else l } }
        check(rank(ex,listOf(2,2),SCOPE)==rr && rank(re,listOf(2,2),SCOPE)==rr);dc++
        val sr=rows(ix,sc)
        fun value(l:Lane)=(l as? Lane.Finite)?.points?.single()?.single() ?: Double.NEGATIVE_INFINITY
        val oracle=sr.map{v -> (0..1).minOf { l -> sr.count{ other -> value(other[l])>=value(v[l]) } }}
        check(rank(sr,listOf(1,1),SCOPE)==Ranks(oracle,oracle.map{v->oracle.count{it<=v}}));sp++
    }
    val orbit=listOf(listOf(c[1],c[2]),listOf(c[2],c[3]),listOf(c[0],c[1]))
    val counts=IntArray(3);var draws=0
    for(a in 0..2)for(b in 0..2)for(e in 0..2){
        val rr=rank(listOf(orbit[a],orbit[(a+b)%3],orbit[(a+e)%3]),listOf(2,2),SCOPE)
        counts[rr.ranks[0]-1]++;draws++
    }
    check(draws==27);for(k in 1..3)check(counts.take(k).sum()*3<=k*draws)
    val errors=mutableListOf<String>()
    fun reject(r:List<List<Lane>>,d:List<Int>,s:String){try{rank(r,d,s);error("should reject")}catch(e:IllegalArgumentException){errors.add(e.message!!)}}
    reject(orbit,listOf(2,2),"ACTUAL_HUNTER_RECEIPT")
    reject(listOf(orbit[0],orbit[1].take(1)),listOf(2,2),SCOPE)
    reject(listOf(listOf(Lane.Unresolved,c[0]),orbit[0]),listOf(2,2),SCOPE)
    reject(listOf(listOf(f(listOf(Double.NaN,0.0)),c[0]),orbit[0]),listOf(2,2),SCOPE)
    reject(listOf(listOf(f(listOf(1.0)),c[0]),orbit[0]),listOf(2,2),SCOPE)
    reject(listOf(listOf(f(),c[0]),orbit[0]),listOf(2,2),SCOPE)
    check(reduce(listOf(listOf(0.0,1.0),listOf(-0.0,1.0))).size==2)
    check(tested==4095&&pc==24570&&dc==4095&&sp==4095&&rejected==1&&errors.size==6)
    val hex=digest.digest().joinToString(""){ "%02x".format(it.toInt() and 255) }
    println("{\"FAP\":null,\"all_absent_rejected\":$rejected,\"digest\":\"$hex\",\"dominated_route_checks\":$dc,\"errors\":[${errors.joinToString(","){ "\"$it\"" }}],\"finite_matrices\":$tested,\"row_permutations\":$pc,\"scalar_special_case_checks\":$sp,\"signed_zero_ties_preserved\":true,\"uniform_anchor_draws\":$draws,\"uniform_anchor_rank_counts\":[${counts.joinToString(",")}]}")
}
