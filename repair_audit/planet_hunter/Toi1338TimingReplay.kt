package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs

private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2 else sorted[mid]
}

fun main(args: Array<String>) {
    val engine = Engine()
    require(args.size == 6)
    for (i in 0..2) {
        val sector = listOf(6, 10, 27)[i]
        val product = checkNotNull(engine.parseTessFitsLightCurve(File(args[i]).readBytes()))
        check(product.headerTicId == "260128333" && product.sector == sector &&
            product.nativeCadenceSeconds == 120.0 && product.fluxColumnName == "PDCSAP_FLUX")
        val t = args[i + 3].toDouble()
        val h = listOf(.140, .221, .1647916666667)[i] // Half-width in days; S27 = 7.91 h / 48, published before observation.
        println("S$sector n=${product.times.size} start=${product.times.first()} end=${product.times.last()}")
        for ((label, time) in listOf("physical" to t, "negative-early" to (t-1.0), "negative-late" to (t+1.0)) +
            if (sector == 27) listOf("linear-anchor" to (args[4].toDouble() + 5.0*(args[4].toDouble()-args[3].toDouble())), "posthoc-published-center" to 2049.9515) else emptyList()) {
            val center = arrayListOf<Double>()
            val sideA = arrayListOf<Double>()
            val sideB = arrayListOf<Double>()
            for (j in product.times.indices) {
                val dt = product.times[j] - time
                val flux = product.fluxes[j]
                if (abs(dt) <= h) center.add(flux)
                if (dt in -3*h..-2*h) sideA.add(flux)
                if (dt in 2*h..3*h) sideB.add(flux)
            }
            val depth = if (center.size >= 20 && sideA.size >= 20 && sideB.size >= 20)
                1e6 * (1.0 - median(center) / ((median(sideA) + median(sideB)) / 2.0)) else Double.NaN
            println("S$sector $label BTJD=$time counts=${sideA.size},${center.size},${sideB.size} relative_box_ppm=$depth")
        }
    }
}
