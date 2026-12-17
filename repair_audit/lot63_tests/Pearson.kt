import kotlin.math.*
    private fun stablePearson(a: List<Double>, b: List<Double>): Double {
        if (a.size != b.size || a.size < 3 || a.any { !it.isFinite() } || b.any { !it.isFinite() }) return Double.NaN
        val sa = a.maxOf { abs(it) }
        val sb = b.maxOf { abs(it) }
        if (sa == 0.0 || sb == 0.0) return Double.NaN
        val x = a.map { it / sa }
        val y = b.map { it / sb }
        val mx = x.average()
        val my = y.average()
        val dx = x.map { it - mx }
        val dy = y.map { it - my }
        val nx = sqrt(dx.sumOf { it * it })
        val ny = sqrt(dy.sumOf { it * it })
        if (nx == 0.0 || ny == 0.0) return Double.NaN
        return dx.indices.sumOf { (dx[it] / nx) * (dy[it] / ny) }.coerceIn(-1.0, 1.0)
    }

fun main() {
check(abs(stablePearson(listOf(1.0,2.0,3.0),listOf(3.0,2.0,1.0))+1)<1e-14)
check(abs(stablePearson(listOf(1e300,2e300,3e300),listOf(1e-300,2e-300,3e-300))-1)<1e-14)
check(stablePearson(listOf(1.0,1.0,1.0),listOf(1.0,2.0,3.0)).isNaN())
check(stablePearson(listOf(1.0,2.0,3.0),listOf(1.0,2.0)).isNaN())
check(stablePearson(listOf(1.0,2.0,Double.NaN),listOf(1.0,2.0,3.0)).isNaN())
println("5/5 PASS")
}