package com.synthesis.engine.exoplanet

import kotlin.math.*

/** Reference calculation for an explicitly standard-normal statistic, not a BLS calibration. */
internal object GaussianTailDiagnostic {
    fun logUpperTail(z: Double): Double {
        if (!z.isFinite() || z < 0.0) return Double.NaN
        if (z < 2.0) {
            // DLMF 7.6.1 (erf power series); subtraction is confined to Q(z) > 0.022.
            val x = z / sqrt(2.0)
            var term = x
            var sum = x
            for (n in 1..40) {
                term *= -(x * x) / n
                sum += term / (2 * n + 1)
            }
            return ln(0.5 - sum / sqrt(PI))
        }
        // DLMF 7.9.1 rescaled to the Mills ratio Q(z)/phi(z).
        var denominator = z
        for (k in 128 downTo 1) denominator = z + k.toDouble() / denominator
        return -0.5 * z * z - 0.5 * ln(2.0 * PI) - ln(denominator)
    }

    /** Šidák union probability under independent trials only. Underflow is unavailable, not zero. */
    fun independentTrialsUpperTail(z: Double, n: Int): Double {
        if (n <= 0) return Double.NaN
        val logP = logUpperTail(z)
        if (!logP.isFinite()) return Double.NaN
        // At this threshold, the relative correction to -log(1-p) = p is below Double precision.
        val logRate = if (logP < -37.0) logP else ln(-ln1p(-exp(logP)))
        val result = -expm1(-exp(ln(n.toDouble()) + logRate))
        return result.takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
    }
}
