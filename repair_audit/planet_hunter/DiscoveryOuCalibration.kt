package com.synthesis.engine.xilon

import kotlin.math.*

/** Research-only profile likelihood for a Gaussian exponential covariance plus known white variances.
 * Fits intercept/slope jointly in innovation space. Do not select or refit this kernel on holdout flux.
 */
internal object DiscoveryOuCalibration {
    data class Score(val noise: HunterCorrelatedTransitDiagnostic.Noise, val n: Int, val deviance: Double)
    fun profile(
        rows: List<HunterJointTransitDiagnostic.Sample>,
        noise: HunterCorrelatedTransitDiagnostic.Noise,
    ): Score? {
        if (rows.size < 10) return null
        val origin = rows.first().time
        val state = DoubleArray(3)
        val z = DoubleArray(3)
        val stationary = noise.amplitude * noise.amplitude
        var stateVar = stationary
        var last = origin
        var s00 = 0.0; var s01 = 0.0; var s11 = 0.0
        var b0 = 0.0; var b1 = 0.0; var sxx = 0.0; var logDet = 0.0
        for ((i, row) in rows.withIndex()) {
            require(row.time.isFinite() && row.weight.isFinite() && row.weight > 0 && row.relativeFlux.isFinite())
            val dt = row.time - last
            require(dt.isFinite() && (i == 0 || dt > 0))
            val u = dt / noise.correlationDays
            val decay = exp(-u)
            stateVar = decay * decay * stateVar - stationary * expm1(-2 * u)
            for (j in state.indices) state[j] *= decay
            val whiteVar = 1.0 / row.weight
            val v = stateVar + whiteVar
            if (v <= 0 || !v.isFinite()) return null
            val gain = stateVar / v
            val scale = 1.0 / sqrt(v)
            z[0] = 1.0
            z[1] = row.time - origin
            z[2] = row.relativeFlux
            for (j in z.indices) {
                val innovation = z[j] - state[j]
                state[j] += gain * innovation
                z[j] = innovation * scale
            }
            stateVar *= whiteVar / v
            val x = z[0]; val t = z[1]; val y = z[2]
            s00 += x*x; s01 += x*t; s11 += t*t
            b0 += x*y; b1 += t*y; sxx += y*y
            logDet += ln(v)
            last = row.time
        }
        val l0 = sqrt(s00)
        if (!l0.isFinite() || l0 <= 0) return null
        val lo = s01 / l0
        val l1 = sqrt(s11 - lo*lo)
        if (!l1.isFinite() || l1 <= 0) return null
        val v0 = b0/l0; val v1 = (b1-lo*v0)/l1
        val q = sxx - v0*v0 - v1*v1
        if (!q.isFinite() || q < -1e-8 * sxx) return null
        val deviance = q.coerceAtLeast(0.0) + logDet
        if (!deviance.isFinite()) return null
        return Score(noise, rows.size, deviance)
    }

    /** Fixed sensitivity grid established before examining B. It is not a claim of model adequacy. */
    val noiseGrid = listOf(HunterCorrelatedTransitDiagnostic.Noise(0.0, .02)) +
        listOf(100.0,250.0,400.0,750.0,1000.0,2000.0,4000.0).flatMap { ppm ->
            listOf(.002,.006,.02,.08,.25).map { tau ->
                HunterCorrelatedTransitDiagnostic.Noise(ppm/1e6,tau)
            }
        }

    fun select(rows: List<HunterJointTransitDiagnostic.Sample>): Score? =
        noiseGrid.mapNotNull { profile(rows,it) }.minByOrNull { it.deviance }
}
