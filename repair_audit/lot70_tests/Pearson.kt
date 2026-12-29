import kotlin.math.*
    private fun pearsonCorrelation(x: List<Double>, y: List<Double>): Float {
        val n = x.size
        if (n < 3 || n != y.size || x.any { !it.isFinite() } || y.any { !it.isFinite() }) return Float.NaN
        val sx = x.maxOf { abs(it) }
        val sy = y.maxOf { abs(it) }
        if (sx == 0.0 || sy == 0.0) return Float.NaN
        val meanX = x.map { it / sx }.average()
        val meanY = y.map { it / sy }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for (i in 0 until n) {
            val dx = x[i] / sx - meanX
            val dy = y[i] / sy - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        return if (denX > 0 && denY > 0) (num / sqrt(denX * denY)).toFloat().coerceIn(-1f, 1f) else Float.NaN
    }


fun main(){
check(pearsonCorrelation(listOf(1e300,2e300,3e300),listOf(1e-300,2e-300,3e-300)) > .999f)
check(pearsonCorrelation(listOf(1.0,1.0,1.0),listOf(1.0,2.0,3.0)).isNaN())
check(pearsonCorrelation(listOf(1.0,2.0,3.0),listOf(1.0,2.0,3.0,4.0)).isNaN())
println("3/3 PASS")
}