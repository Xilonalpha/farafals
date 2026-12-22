package com.synthesis.engine.xilon

import kotlin.math.sqrt

/**
 * Fixed-A sector contrasts with inverse conditional variance weights.
 * The reported upper bound uses Cauchy-Schwarz, not independence:
 * SD(sum(w_i X_i)) <= sum(w_i SD(X_i)).
 * Neither error is a calibrated detection significance or FAP.
 */
internal object HunterHeldoutStack {
    data class Measurement(val sector: Int, val depth: Double, val conditionalError: Double)
    data class Evidence(val sectors: List<Int>, val depth: Double,
                        val covarianceAgnosticConditionalErrorUpperBound: Double,
                        val independenceOnlyConditionalError: Double,
                        val minimumDepth: Double, val maximumDepth: Double)
    fun combine(rows: List<Measurement>): Evidence? {
        if (rows.isEmpty() || rows.map { it.sector }.distinct().size != rows.size ||
            rows.any { it.sector <= 0 || !it.depth.isFinite() ||
                !it.conditionalError.isFinite() || it.conditionalError <= 0 }) return null
        val scale = rows.minOf { it.conditionalError }
        val weights = rows.map { (scale / it.conditionalError).let { q -> q*q } }
        val norm = weights.sum()
        if (!norm.isFinite() || norm <= 0) return null
        val w = weights.map { it / norm }
        val depth = rows.indices.sumOf { w[it] * rows[it].depth }
        val upper = rows.indices.sumOf { w[it] * rows[it].conditionalError }
        val independent = scale / sqrt(norm)
        if (!depth.isFinite() || !upper.isFinite() || !independent.isFinite()) return null
        return Evidence(rows.map { it.sector },depth,upper,independent,
            rows.minOf { it.depth }, rows.maxOf { it.depth })
    }
}
