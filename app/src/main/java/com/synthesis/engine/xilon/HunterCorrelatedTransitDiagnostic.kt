package com.synthesis.engine.xilon

import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.sqrt

/**
 * Fixed-parameter Gaussian correlated-noise diagnostic. Fits both exposure-
 * integrated transit profiles and a nuisance level and slope simultaneously.
 * The exponential kernel is implemented as an OU state-space innovation.
 * No mask, no interpolated data and no statistically calibrated alert/FAP.
 */
internal object HunterCorrelatedTransitDiagnostic {
    data class Noise(val amplitude: Double, val correlationDays: Double) {
        init {
            require(amplitude.isFinite() && amplitude >= 0.0 && (amplitude*amplitude).isFinite())
            require(correlationDays.isFinite() && correlationDays > 0.0)
        }
    }

    data class Fit(
        val baseline: Double, val baselineSlopePerDay: Double, val primaryDepth: Double,
        val secondaryDepth: Double, val secondaryConditionalError: Double, val rows: Long,
    )

    fun fit(
        samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        primary: HunterJointTransitDiagnostic.FixedTransit,
        secondary: HunterJointTransitDiagnostic.FixedTransit,
        exposureDays: Double, noise: Noise, checkCancelled: () -> Unit = {},
    ): Fit? {
        require(exposureDays.isFinite() && exposureDays > 0 &&
            exposureDays < minOf(primary.period,secondary.period) / 2)
        checkCancelled()
        val ncol = 4
        val normal = Array(ncol) { DoubleArray(ncol) }
        val rhs = DoubleArray(ncol)
        val state = DoubleArray(ncol + 1)
        val z = DoubleArray(ncol + 1)
        val stationary = noise.amplitude * noise.amplitude
        var stateVar = stationary
        var origin = 0.0
        var last = 0.0
        var used = 0L
        for (row in samples) {
            if (used > 0L && used % 256 == 0L) checkCancelled()
            require(row.time.isFinite() && row.weight.isFinite() && row.weight > 0.0 &&
                row.relativeFlux.isFinite())
            if (used == 0L) origin = row.time
            else {
                val dt = row.time - last
                require(dt.isFinite() && dt > 0.0)
                val u = dt / noise.correlationDays
                val decay = exp(-u)
                stateVar = decay * decay * stateVar - stationary * expm1(-2.0 * u)
                for (i in state.indices) state[i] *= decay
            }
            val whiteVar = 1.0 / row.weight
            val v = stateVar + whiteVar
            if (v <= 0.0 || !v.isFinite()) return null
            val gain = stateVar / v
            val scale = 1.0 / sqrt(v)
            z[0] = 1.0
            z[1] = row.time - origin
            if (!z[1].isFinite()) return null
            z[2] = -primary.exposureProfile(row.time, exposureDays)
            z[3] = -secondary.exposureProfile(row.time, exposureDays)
            z[4] = row.relativeFlux
            for (i in z.indices) {
                val innovation = z[i] - state[i]
                state[i] += gain * innovation
                z[i] = innovation * scale
            }
            stateVar *= whiteVar / v
            for (i in 0 until ncol) {
                rhs[i] += z[i] * z[4]
                for (j in 0..i) normal[i][j] += z[i] * z[j]
            }
            last = row.time
            used++
        }
        checkCancelled()
        if (used <= ncol) return null
        // Standardize before Cholesky so a long time coordinate does not
        // dominate the floating-point condition check. Reject singular fits.
        val q = DoubleArray(ncol) { sqrt(normal[it][it]) }
        if (q.any { !it.isFinite() || it <= 0.0 }) return null
        val l = Array(ncol) { DoubleArray(ncol) }
        for (i in 0 until ncol) {
            for (j in 0..i) {
                var a = normal[i][j] / q[i] / q[j]
                for (k in 0 until j) a -= l[i][k] * l[j][k]
                if (i == j) {
                    if (!a.isFinite() || a <= 64 * Math.ulp(1.0)) return null
                    l[i][j] = sqrt(a)
                } else l[i][j] = a / l[j][j]
            }
        }
        val coeff = DoubleArray(ncol)
        for (i in 0 until ncol) {
            var a = rhs[i] / q[i]
            for (k in 0 until i) a -= l[i][k] * coeff[k]
            coeff[i] = a / l[i][i]
        }
        for (i in ncol-1 downTo 0) {
            var a = coeff[i]
            for (k in i+1 until ncol) a -= l[k][i] * coeff[k]
            coeff[i] = a / l[i][i]
        }
        for (i in coeff.indices) coeff[i] /= q[i]
        // Last diagonal of (XᵀC⁻¹X)⁻¹ equals inverse final pivot
        // on this scaling. Conditional on known kernel and measurement variances.
        val error = 1.0 / l[3][3] / q[3]
        if (coeff.any { !it.isFinite() } || !error.isFinite() || error <= 0.0) return null
        return Fit(coeff[0],coeff[1],coeff[2],coeff[3],error,used)
    }
}
