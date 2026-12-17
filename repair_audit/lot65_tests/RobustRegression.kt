import kotlin.math.abs
internal fun robustScores(values: List<Double>): List<Double> {
    if (values.size < 3 || values.any { !it.isFinite() }) return emptyList()
    val scale = values.maxOf { abs(it) }
    if (scale == 0.0) return emptyList()
    val scaled = values.map { it / scale }
    fun median(xs: List<Double>): Double {
        val sorted = xs.sorted()
        val m = sorted.size / 2
        return if (sorted.size % 2 == 0) sorted[m-1] / 2 + sorted[m] / 2 else sorted[m]
    }
    val center = median(scaled)
    val deviations = scaled.map { abs(it - center) }
    val mad = median(deviations)
    if (mad <= 0.0) return emptyList()
    return deviations.map { (0.6745 * it / mad).let { score -> if (score.isFinite()) score else Double.NaN } }
}

fun main() {
 val v=listOf(1.0,2.0,3.0,4.0,100.0)
 check(robustScores(v).last()>3.5)
 check(robustScores(v).take(4).all{it<3.5})
 check(robustScores(v.map{it*1e298}).last()>3.5)
 check(robustScores(v.map{it*1e-300}).last()>3.5)
 check(robustScores(listOf(1.0,1.0,1.0,9.0)).isEmpty())
 check(robustScores(listOf(1.0,Double.NaN,3.0)).isEmpty())
 println("6/6 PASS")
}
