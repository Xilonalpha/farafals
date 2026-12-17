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

    data class LinearEphemerisFit(
        val t0Bjd: Double,
        val sigmaT0Days: Double,
        val periodDays: Double,
        val sigmaPeriodDays: Double,
        val covT0Period: Double,
        val chiSquared: Double,
        val degreesOfFreedom: Int
    )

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
        val sigmaT0 = hypot(scale / sqrt(sum), center * sigmaP)
        val covT0P = -center * sigmaP * sigmaP
        val chi2 = xs.indices.sumOf { ((ys[it] - my - (xs[it] - mx) * period) / timingErrorsDays[it]).pow(2) }
        if (!t0.isFinite() || !period.isFinite() || period <= 0.0 || !chi2.isFinite() || !sigmaT0.isFinite() || !sigmaP.isFinite() || !covT0P.isFinite()) return null
        return LinearEphemerisFit(
            t0Bjd = t0,
            sigmaT0Days = sigmaT0,
            periodDays = period,
            sigmaPeriodDays = sigmaP,
            covT0Period = covT0P,
            chiSquared = chi2,
            degreesOfFreedom = (epochIndices.size - 2).coerceAtLeast(0)
        )
    }

    /**
     * Estimates parameter uncertainties and Schwarz BIC approximation (Kass & Raftery 1995)
     * plus Carter et al. (2008) analytical transit Fisher-matrix timing/depth/radius scaling.
     *
     * SYN-024: Keeps pure BIC posterior (`posteriorProbabilityPercent` / `rawBicPosteriorPercent`)
     * strictly separate from heuristic consistency-weighted scores.
     * SYN-025: Separates single-transit mid-transit timing error (`timingErrorDays`) from orbital
     * period uncertainty (`periodErrorDays`), returning `Double.NaN` and `isPeriodIdentifiable = false`
     * unless consecutive epochs and ingress fraction are supplied.
     * SYN-026: Accepts explicit `independentTrialsCount` and explicitly labels the Šidák/Bonferroni
     * bound as approximate (real BLS grids require injection-recovery/bootstrap calibration).
     */
    fun estimatePosteriorUncertainty(
        rawConfidenceScore: Double = 0.0,
        snrSigma: Double = 0.0,
        depthConsistency: Double = 1.0,
        dataPointsCount: Int = 0,
        inTransitPointsCount: Int = 0,
        deltaChiSquared: Double = Double.NaN,
        transitDepthPpm: Double = 0.0,
        planetRadiusEarth: Double = 0.0,
        transitDurationHours: Double = Double.NaN,
        numTransitsObserved: Int = 1,
        independentTrialsCount: Int? = null,
        ingressFractionMeasured: Double? = null,
        consecutiveEpochsVerified: Boolean = false
    ): BayesianUncertaintyMetrics {
        if (dataPointsCount < 5 || inTransitPointsCount <= 0 || inTransitPointsCount >= dataPointsCount || !snrSigma.isFinite() || snrSigma <= 0.0) {
            return BayesianUncertaintyMetrics(fapMethodNote = "Date insuficiente")
        }
        val safeSnr = snrSigma
        val logBayesFactor = if (deltaChiSquared.isFinite()) (deltaChiSquared - 4.0 * ln(dataPointsCount.toDouble())) / 2.0 else Double.NaN
        val bayesFactor = exp(logBayesFactor).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        val rawBicPosterior = 100.0 / (1.0 + exp(-logBayesFactor))
        val consistencyScore = if (depthConsistency in 0.0..1.0) rawBicPosterior * (0.5 + 0.5 * depthConsistency) else Double.NaN
        val effectiveTrials = independentTrialsCount?.takeIf { it > 0 } ?: 0
        val singleTrialFap = 0.5 * erfcApprox(safeSnr / sqrt(2.0))
        val fap = if (effectiveTrials > 0 && singleTrialFap > 0.0) -expm1(effectiveTrials * ln1p(-singleTrialFap)) else Double.NaN
        val fapNote = if (effectiveTrials > 0) "Aproximare Gaussiană Šidák, trialuri independente; nu este FAP BLS calibrată" else "N/A: număr de trialuri independente necunoscut"

        // Carter et al. (2008) analytical Fisher uncertainties:
        // sigma_depth / depth = 1 / SNR
        val depthErrPpm = if (transitDepthPpm.isFinite() && transitDepthPpm > 0.0 && transitDepthPpm < 1e6) {
            (transitDepthPpm / safeSnr).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        } else {
            Double.NaN
        }

        // sigma_Rp / Rp = sqrt( (0.5 / SNR)^2 + (sigma_Rstar / Rstar)^2 ), requires measured stellar radius uncertainty
        val relRadiusErr = Double.NaN // Stellar radius uncertainty was not supplied.
        val radiusErrEarth = if (planetRadiusEarth.isFinite() && planetRadiusEarth > 0.0) {
            planetRadiusEarth * relRadiusErr
        } else {
            Double.NaN
        }

        // Carter et al. (2008, ApJ 689:499) mid-transit timing precision:
        //   sigma_t0 = (T_dur / (sqrt(2) * SNR)) * sqrt(tau_ingress / T_dur)
        val durationDays = if (transitDurationHours.isFinite() && transitDurationHours > 0.0) {
            transitDurationHours / 24.0
        } else {
            Double.NaN
        }
        val ingressFraction = ingressFractionMeasured?.takeIf { it > 0.0 && it <= 0.5 } ?: Double.NaN
        val timingErrDays = (durationDays / safeSnr * sqrt(ingressFraction / 2.0)).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN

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

        // No calibrated posterior interval is available.
        val sigmaConfidence = Double.NaN // No calibrated posterior interval available.
        val medianConf = rawBicPosterior

        return BayesianUncertaintyMetrics(
            periodErrorDays = periodErrDays,
            radiusErrorEarth = radiusErrEarth,
            depthErrorPpm = depthErrPpm,
            posteriorProbabilityPercent = rawBicPosterior,
            medianConfidence = medianConf,
            plusError1Sigma = sigmaConfidence.coerceAtMost(100.0 - medianConf),
            minusError1Sigma = sigmaConfidence.coerceAtMost(medianConf),
            bayesFactorVsFlat = bayesFactor,
            falseAlarmProbabilityFap = fap,
            timingErrorDays = timingErrDays,
            isPeriodIdentifiable = isPeriodIdentifiable,
            rawBicPosteriorPercent = rawBicPosterior,
            consistencyAdjustedScorePercent = consistencyScore,
            fapTrialsAssumed = effectiveTrials,
            fapMethodNote = fapNote
        )
    }

    /**
     * Complementary error function erfc(x) via Abramowitz & Stegun (7.1.26), max error < 1.5e-7.
     */
    private fun erfcApprox(x: Double): Double {
        if (x < 0.0) return 2.0 - erfcApprox(-x)
        val t = 1.0 / (1.0 + 0.3275911 * x)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        return (poly * exp(-x * x)).coerceIn(0.0, 1.0)
    }
}
