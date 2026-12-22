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
    data class Noise(val amplitude: Double, val correlationDays: Double, val jitter: Double = 0.0) {
        init {
            require(amplitude.isFinite() && amplitude >= 0.0 && (amplitude*amplitude).isFinite())
            require(correlationDays.isFinite() && correlationDays > 0.0)
            require(jitter.isFinite() && jitter >= 0.0 && (jitter*jitter).isFinite())
        }
    }

    data class Fit(
        val baseline: Double, val baselineSlopePerDay: Double, val primaryDepth: Double,
        val secondaryDepth: Double, val secondaryConditionalError: Double, val rows: Long,
        val primaryConditionalError: Double, val depthDifferenceConditionalError: Double,
    )

    /** Conditional model-sensitivity evidence for an A-frozen ephemeris. These
     * scenarios are reference models, NOT estimated photometric covariance,
     * independent nulls, or a calibrated acceptance rule. All are reported.
     * This uses the same weighted, exposure-integrated GLS as the joint fit.
     */
    data class FixedPhaseEvidence(val model: String, val noise: Noise, val phase: Double,
        val coveredWindows: Int, val fit: Fit?)

    fun fixedPhaseSensitivity(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationHours: Double, exposureDays: Double, checkCancelled: () -> Unit = {}): List<FixedPhaseEvidence>? {
        if (!period.isFinite() || period <= 0.0 || !epoch.isFinite() ||
            !durationHours.isFinite() || durationHours <= 0.0 || durationHours / 24 >= period / 2 ||
            !exposureDays.isFinite() || exposureDays <= 0.0 || exposureDays >= period / 2 || rows.size < 5) return null
        if (rows.indices.any { i -> val row = rows[i]; !row.btjd.isFinite() || !row.detrendedFlux.isFinite() ||
            row.fluxError?.let { it.isFinite() && it > 0.0 && (1.0 / (it*it)).let { w -> w.isFinite() && w > 0.0 } } != true ||
            (i > 0 && row.btjd <= rows[i-1].btjd) }) return null
        val transit = HunterJointTransitDiagnostic.FixedTransit(period,epoch,durationHours / 24)
        val phases = listOf(0.0,.25,.5,.75)
        val models = listOf("WHITE_REPORTED_ERRORS" to Noise(0.0,.02),
            "OU_REFERENCE_400_PPM_0_02_D" to Noise(.0004,.02), "OU_REFERENCE_1000_PPM_0_08_D" to Noise(.001,.08))
        val samples = rows.asSequence().map { row -> HunterJointTransitDiagnostic.Sample(row.btjd,
            row.detrendedFlux, 1.0 / (row.fluxError!! * row.fluxError)) }
        val coverage = phases.associateWith { phase ->
            val template = transit.copy(epoch=epoch+period*phase)
            val counts = mutableMapOf<Long,Int>()
            rows.forEachIndexed { i,r ->
                if ((i and 255) == 0) checkCancelled()
                if (template.exposureProfile(r.btjd,exposureDays) > 0) {
                    val cycle = kotlin.math.round((r.btjd-template.epoch)/period)
                    if (cycle.isFinite() && kotlin.math.abs(cycle) < 4503599627370496.0)
                        counts.merge(cycle.toLong(),1,Int::plus)
                }
            }
            counts.values.count { it >= 2 }
        }
        return models.flatMap { (model,noise) -> phases.map { phase ->
            checkCancelled()
            val nuisance = if (phase == 0.0) transit.copy(epoch=epoch+.5*period) else transit
            val target = transit.copy(epoch=epoch+phase*period)
            FixedPhaseEvidence(model,noise,phase,coverage.getValue(phase),
                fit(samples,nuisance,target,exposureDays,noise,checkCancelled))
        } }
    }

    fun fit(
        samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        primary: HunterJointTransitDiagnostic.FixedTransit,
        secondary: HunterJointTransitDiagnostic.FixedTransit,
        exposureDays: Double, noise: Noise, checkCancelled: () -> Unit = {},
    ): Fit? {
        require(exposureDays.isFinite() && exposureDays > 0 &&
            exposureDays < minOf(primary.period,secondary.period) / 2)
        return fitProfiles(samples, { primary.exposureProfile(it,exposureDays) },
            { secondary.exposureProfile(it,exposureDays) }, noise, checkCancelled)
    }

    /** Same celerite2-verified exponential-covariance solver with independently
     * defined normalized exposure-integrated templates. */
    internal fun fitProfiles(samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        primaryProfile: (Double) -> Double, secondaryProfile: (Double) -> Double,
        noise: Noise, checkCancelled: () -> Unit = {}): Fit? {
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
            val whiteVar = 1.0 / row.weight + noise.jitter*noise.jitter
            val v = stateVar + whiteVar
            if (v <= 0.0 || !v.isFinite()) return null
            val gain = stateVar / v
            val scale = 1.0 / sqrt(v)
            z[0] = 1.0
            z[1] = row.time - origin
            if (!z[1].isFinite()) return null
            z[2] = -primaryProfile(row.time)
            z[3] = -secondaryProfile(row.time)
            if(!z[2].isFinite() || !z[3].isFinite()) return null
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
        // Var(c^T beta) = ||L^-1 D^-1 c||². In particular retain the
        // covariance of the two depth estimates for odd/even comparisons.
        fun contrastError(first: Double, second: Double): Double {
            val x = DoubleArray(ncol)
            x[2] = first/q[2]; x[3] = second/q[3]
            for (i in 0 until ncol) {
                for (j in 0 until i) x[i] -= l[i][j]*x[j]
                x[i] /= l[i][i]
            }
            return sqrt(x.sumOf{it*it})
        }
        val firstError=contrastError(1.0,0.0)
        val differenceError=contrastError(-1.0,1.0)
        if (coeff.any { !it.isFinite() } || listOf(error,firstError,differenceError).any { !it.isFinite()||it<=0 }) return null
        return Fit(coeff[0],coeff[1],coeff[2],coeff[3],error,used,firstError,differenceError)
    }
}
