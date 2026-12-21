package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.BayesianUncertaintyMetrics
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Analytical Bayesian Model Comparison (BIC / Bayes Factor) & Carter et al. (2008)
 * Transit Parameter Fisher-Matrix Uncertainty Estimator.
 */
@Singleton
class BayesianUncertaintyEngine @Inject constructor() {

    fun calculateUncertainty(value: Double, noiseFloor: Double): Double {
        if (!value.isFinite() || !noiseFloor.isFinite() || noiseFloor <= 0.0) return Double.NaN
        return noiseFloor // No assumed calibration uncertainty.
    }

    /** Difference in chi-square on identical observations with common known Gaussian errors. */
    data class BicComparisonEvidence(
        val observationCount: Int,
        val flatParameterCount: Int,
        val transitParameterCount: Int,
        val chiSquaredFlatMinusTransit: Double,
    )

    data class LinearEphemerisFit(
        val t0Bjd: Double,
        val sigmaT0Days: Double,
        val periodDays: Double,
        val sigmaPeriodDays: Double,
        val covT0Period: Double,
        val chiSquared: Double,
        val degreesOfFreedom: Int,
        val weightedEpochCenter: Double,
        val sigmaAtWeightedEpochDays: Double,
    ) {
        // Equivalent to sqrt(var(T0) + n² var(P) + 2n cov(T0,P)) without cancellation.
        fun predictionUncertaintyDays(epoch: Double): Double? = hypot(
            sigmaAtWeightedEpochDays, (epoch - weightedEpochCenter) * sigmaPeriodDays
        ).takeIf { epoch.isFinite() && it.isFinite() && it > 0.0 }
    }

    /**
     * Weighted linear least-squares ephemeris regression: t_i = t0 + n_i * P.
     * Requires >= 2 distinct epoch indices with strictly positive finite timing uncertainties.
     */
    fun fitLinearEphemeris(
        epochIndices: List<Int>,
        midTransitTimesBjd: List<Double>,
        timingErrorsDays: List<Double>
    ): LinearEphemerisFit? {
        if (epochIndices.size < 2 ||
            epochIndices.size != midTransitTimesBjd.size ||
            epochIndices.size != timingErrorsDays.size
        ) return null
        if (epochIndices.distinct().size != epochIndices.size) return null

        if (midTransitTimesBjd.any { !it.isFinite() } || timingErrorsDays.any { !it.isFinite() || it <= 0.0 }) return null
        val scale = timingErrorsDays.minOrNull()!!
        val weights = timingErrorsDays.map { (scale / it).pow(2) }
        val sum = weights.sum()
        val x0 = epochIndices.first().toDouble()
        val y0 = midTransitTimesBjd.first()
        val xs = epochIndices.map { it.toDouble() - x0 }
        val ys = midTransitTimesBjd.map { it - y0 }
        val mx = xs.indices.sumOf { weights[it] * xs[it] } / sum
        val my = ys.indices.sumOf { weights[it] * ys[it] } / sum
        val xx = xs.indices.sumOf { weights[it] * (xs[it] - mx).pow(2) }
        if (!xx.isFinite() || xx <= 0.0) return null
        val period = xs.indices.sumOf { weights[it] * (xs[it] - mx) * (ys[it] - my) } / xx
        val center = x0 + mx
        val t0 = y0 + (my - center * period)
        val sigmaP = scale / sqrt(xx)
        val sigmaAtCenter = scale / sqrt(sum)
        val sigmaT0 = hypot(sigmaAtCenter, center * sigmaP)
        val covT0P = -center * sigmaP * sigmaP
        val chi2 = xs.indices.sumOf { ((ys[it] - my - (xs[it] - mx) * period) / timingErrorsDays[it]).pow(2) }
        if (!t0.isFinite() || !period.isFinite() || period <= 0.0 || !chi2.isFinite() || !sigmaT0.isFinite() || !sigmaP.isFinite() || sigmaP <= 0.0 || sigmaAtCenter <= 0.0 || !covT0P.isFinite()) return null
        return LinearEphemerisFit(
            t0Bjd = t0,
            sigmaT0Days = sigmaT0,
            periodDays = period,
            sigmaPeriodDays = sigmaP,
            covT0Period = covT0P,
            chiSquared = chi2,
            degreesOfFreedom = epochIndices.size - 2,
            weightedEpochCenter = center,
            sigmaAtWeightedEpochDays = sigmaAtCenter
        )
    }

    /**
     * Conditional diagnostics. BIC needs explicitly supplied fits on the same observations and
     * likelihood; its equal-prior weight is not a probability that the candidate is a planet.
     * Carter timing uses independently justified integrated white-noise Q, measured first-to-fourth
     * duration T14 and ingress fraction tau/T14. An arbitrary reported SNR is not Q or a null z-score.
     */
    fun estimatePosteriorUncertainty(
        depthConsistency: Double = Double.NaN,
        dataPointsCount: Int = 0,
        inTransitPointsCount: Int = 0,
        bicComparison: BicComparisonEvidence? = null,
        transitDepthPpm: Double = 0.0,
        transitDurationHours: Double = Double.NaN,
        numTransitsObserved: Int = 1,
        independentTrialsCount: Int? = null,
        ingressFractionMeasured: Double? = null,
        consecutiveEpochsVerified: Boolean = false,
        integratedWhiteNoiseQ: Double? = null,
        standardNormalNullStatistic: Double? = null
    ): BayesianUncertaintyMetrics {
        if (dataPointsCount < 5 || inTransitPointsCount <= 0 || inTransitPointsCount >= dataPointsCount) {
            return BayesianUncertaintyMetrics(fapMethodNote = "Insufficient data")
        }

        val logBayesFactor = bicComparison?.takeIf {
            it.observationCount == dataPointsCount && it.flatParameterCount in 0 until it.observationCount &&
                it.transitParameterCount in 0 until it.observationCount &&
                it.chiSquaredFlatMinusTransit.isFinite()
        }?.let {
            (it.chiSquaredFlatMinusTransit -
                (it.transitParameterCount - it.flatParameterCount) * ln(dataPointsCount.toDouble())) / 2.0
        } ?: Double.NaN
        val bayesFactor = exp(logBayesFactor).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        val equalPriorWeight = if (logBayesFactor >= 0.0) {
            100.0 / (1.0 + exp(-logBayesFactor))
        } else {
            val odds = exp(logBayesFactor)
            100.0 * odds / (1.0 + odds)
        }
        val consistencyScore = if (depthConsistency in 0.0..1.0) equalPriorWeight * (0.5 + 0.5 * depthConsistency) else Double.NaN
        val effectiveTrials = independentTrialsCount?.takeIf { it > 0 } ?: 0
        val fap = standardNormalNullStatistic?.let {
            GaussianTailDiagnostic.independentTrialsUpperTail(it, effectiveTrials)
        } ?: Double.NaN
        val fapNote = if (fap.isFinite()) {
            "One-sided standard-normal Šidák diagnostic for independent trials; not a calibrated BLS FAP"
        } else {
            "Unavailable: independent trials and a standard-normal null statistic required; underflow is not zero"
        }

        val q = integratedWhiteNoiseQ?.takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        val depthErrPpm = if (transitDepthPpm.isFinite() && transitDepthPpm > 0.0 && transitDepthPpm < 1e6) {
            (transitDepthPpm / q).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        } else Double.NaN

        // Carter's T is midpoint-of-ingress to midpoint-of-egress: T = T14 - tau.
        val durationDays = if (transitDurationHours.isFinite() && transitDurationHours > 0.0) transitDurationHours / 24.0 else Double.NaN
        val ingressFraction = ingressFractionMeasured?.takeIf { it > 0.0 && it <= 0.5 } ?: Double.NaN
        val timingErrDays = (durationDays / q * sqrt(ingressFraction * (1.0 - ingressFraction) / 2.0))
            .takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN

        // SYN-025: Period is NOT identifiable from a single transit (numTransitsObserved <= 1).
        // For >= 2 consecutive transits without full epoch timestamps, scaling assumes uniform baseline span;
        // prefer fitLinearEphemeris() when individual epoch times are known.
        val isPeriodIdentifiable = consecutiveEpochsVerified && numTransitsObserved >= 2 && timingErrDays.isFinite()
        val periodErrDays = if (isPeriodIdentifiable) {
            val n = numTransitsObserved.toDouble()
            // Exact variance of slope for N consecutive equal-error epochs n_i = 0..N-1:
            // sigma_P = sigma_t0 * sqrt(12 / (N * (N^2 - 1)))
            timingErrDays * sqrt(12.0 / (n * (n * n - 1.0)))
        } else {
            Double.NaN
        }

        return BayesianUncertaintyMetrics(
            periodErrorDays = periodErrDays,
            radiusErrorEarth = Double.NaN, // Stellar radius error/covariance were not supplied.
            depthErrorPpm = depthErrPpm,
            bayesFactorVsFlat = bayesFactor,
            falseAlarmProbabilityFap = fap,
            timingErrorDays = timingErrDays,
            isPeriodIdentifiable = isPeriodIdentifiable,
            consistencyAdjustedScorePercent = consistencyScore,
            fapTrialsAssumed = if (fap.isFinite()) effectiveTrials else 0,
            fapMethodNote = fapNote,
            equalPriorBicWeightPercent = equalPriorWeight,
            logBicEvidenceProxyVsFlat = logBayesFactor,
        )
    }
}
