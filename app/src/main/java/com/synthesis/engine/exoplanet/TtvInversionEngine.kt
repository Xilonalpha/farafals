package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.TtvCompanionAnalysis
import com.synthesis.domain.model.exoplanet.TtvObservedTransit
import com.synthesis.engine.physics.AstrophysicsConstants
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Transit Timing Variation (TTV) Analytical Inversion Engine
 *
 * Uses chi-squared significance testing against a linear ephemeris,
 * weighted sinusoidal periodogram search for the TTV super-period P_TTV,
 * and Lithwick, Xie & Wu (2012, ApJ 761:122) near-MMR analytical mass scaling.
 */
@Singleton
class TtvInversionEngine @Inject constructor() {

    fun analyzeTtvResiduals(
        candidateName: String,
        primaryPeriodDays: Double,
        primaryRadiusEarth: Double,
        stellarMassSun: Double,
        stellarRadiusSun: Double,
        stellarTeffK: Double,
        observedTransits: List<TtvObservedTransit>
    ): TtvCompanionAnalysis {
        if (observedTransits.size < 6 ||
            observedTransits.map { it.epochIndex }.distinct().size != observedTransits.size ||
            !primaryRadiusEarth.isFinite() || primaryRadiusEarth <= 0.0 ||
            !primaryPeriodDays.isFinite() || primaryPeriodDays <= 0.0 ||
            !stellarMassSun.isFinite() || stellarMassSun <= 0.0 ||
            !stellarRadiusSun.isFinite() || stellarRadiusSun <= 0.0 ||
            !stellarTeffK.isFinite() || stellarTeffK <= 0.0
        ) {
            return TtvCompanionAnalysis(
                primaryCandidateName = candidateName,
                primaryPeriodDays = primaryPeriodDays,
                primaryRadiusEarth = primaryRadiusEarth,
                ttvAmplitudeMinutes = 0.0,
                superPeriodDays = 0.0,
                estimatedCompanionPeriodDays = 0.0,
                estimatedCompanionMassEarth = 0.0,
                resonanceRatio = "Date insuficiente sau parametri fizici invalizi",
                companionSemiMajorAxisAu = 0.0,
                companionEquilibriumTempK = 0.0,
                isCompanionInHabitableZone = false,
                confidenceSigma = 0.0,
                observedTransits = observedTransits,
                isModelHypothesisDegenerate = true
            )
        }

        // SYN-019: Validate finite residuals and strictly positive finite timing uncertainties (do NOT silently overwrite < 0.1 min)
        val hasInvalidTiming = observedTransits.any {
            !it.bjdTransitMidpoint.isFinite() || it.bjdTransitMidpoint <= 0.0 || !it.timingResidualMinutes.isFinite() || !it.timingErrorMinutes.isFinite() || it.timingErrorMinutes <= 0.0
        }
        if (hasInvalidTiming) {
            return TtvCompanionAnalysis(
                primaryCandidateName = candidateName,
                primaryPeriodDays = primaryPeriodDays,
                primaryRadiusEarth = primaryRadiusEarth,
                ttvAmplitudeMinutes = Double.NaN,
                superPeriodDays = Double.NaN,
                estimatedCompanionPeriodDays = 0.0,
                estimatedCompanionMassEarth = 0.0,
                resonanceRatio = "Incertitudini temporale invalide (<= 0 sau NaN); nu se impută noise floor artificial",
                companionSemiMajorAxisAu = 0.0,
                companionEquilibriumTempK = 0.0,
                isCompanionInHabitableZone = false,
                confidenceSigma = 0.0,
                observedTransits = observedTransits,
                isModelHypothesisDegenerate = true
            )
        }

        // Weighted linear ephemeris correction (intercept and slope).
        val errors = observedTransits.map { it.timingErrorMinutes }
        val scale = errors.minOrNull()!!
        val weights = errors.map { (scale / it).pow(2) }
        val sumW = weights.sum()
        val epochs = observedTransits.map { it.epochIndex.toDouble() }
        val meanX = epochs.indices.sumOf { weights[it] * epochs[it] } / sumW
        val meanY = epochs.indices.sumOf { weights[it] * observedTransits[it].timingResidualMinutes } / sumW
        val xx = epochs.indices.sumOf { weights[it] * (epochs[it] - meanX).pow(2) }
        val slope = if (xx > 0.0) epochs.indices.sumOf { weights[it] * (epochs[it] - meanX) * (observedTransits[it].timingResidualMinutes - meanY) } / xx else Double.NaN
        val centeredResiduals = epochs.indices.map { observedTransits[it].timingResidualMinutes - meanY - slope * (epochs[it] - meanX) }

        // Chi-squared test against flat linear ephemeris (O - C = 0)
        var chi2 = 0.0
        for (i in centeredResiduals.indices) {
            val z = centeredResiduals[i] / errors[i]
            chi2 += z * z
        }
        val df = (observedTransits.size - 2).coerceAtLeast(1)
        val dfD = df.toDouble()
        // Wilson-Hilferty normal approximation to chi-squared(df) upper-tail z-score
        val confidenceSigma = if (chi2.isFinite() && chi2 > 0.0) {
            val whTerm = (chi2 / dfD).pow(1.0 / 3.0) - (1.0 - 2.0 / (9.0 * dfD))
            (whTerm / sqrt(2.0 / (9.0 * dfD))).coerceAtLeast(0.0)
        } else {
            0.0
        }

        // Empirical semi-amplitude from RMS of centered residuals (sqrt(2) * RMS for sinusoid)
        val rmsResidualMin = sqrt(centeredResiduals.map { it * it }.average())
        val amplitudeMin = sqrt(2.0) * rmsResidualMin

        // Estimate TTV super-period via weighted DFT / sine-fit on epoch times t_i = epoch * P_1
        val timesDays = observedTransits.map { it.epochIndex.toDouble() * primaryPeriodDays }
        val baselineDays = ((timesDays.maxOrNull() ?: 0.0) - (timesDays.minOrNull() ?: 0.0))
            .coerceAtLeast(primaryPeriodDays * 2.0)

        val minSuperP = (primaryPeriodDays * 3.0).coerceAtLeast(5.0)
        val maxSuperP = (baselineDays * 2.5).coerceAtLeast(minSuperP * 2.0)
        var bestSuperPeriod = baselineDays
        var bestFittedAmpMin = amplitudeMin
        var bestPower = -1.0

        val steps = 80
        for (k in 0..steps) {
            val frac = k.toDouble() / steps.toDouble()
            val pTrial = minSuperP * (maxSuperP / minSuperP).pow(frac)
            val omega = 2.0 * PI / pTrial
            var wCos = 0.0
            var wSin = 0.0
            var wCos2 = 0.0
            var wSin2 = 0.0
            var wCosSin = 0.0
            for (i in centeredResiduals.indices) {
                val w = 1.0 / (errors[i] * errors[i])
                val c = cos(omega * timesDays[i])
                val s = sin(omega * timesDays[i])
                wCos += w * centeredResiduals[i] * c
                wSin += w * centeredResiduals[i] * s
                wCos2 += w * c * c
                wSin2 += w * s * s
                wCosSin += w * c * s
            }
            val det = wCos2 * wSin2 - wCosSin * wCosSin
            val aCos: Double
            val aSin: Double
            if (abs(det) > 1e-12) {
                aCos = (wSin2 * wCos - wCosSin * wSin) / det
                aSin = (wCos2 * wSin - wCosSin * wCos) / det
            } else {
                aCos = if (wCos2 > 1e-9) wCos / wCos2 else 0.0
                aSin = if (wSin2 > 1e-9) wSin / wSin2 else 0.0
            }
            val ampTrial = hypot(aCos, aSin)
            val power = aCos * wCos + aSin * wSin
            if (power.isFinite() && ampTrial.isFinite() && power > bestPower) {
                bestPower = power
                bestSuperPeriod = pTrial
                bestFittedAmpMin = ampTrial
            }
        }

        val effectiveAmpMin = if (bestFittedAmpMin.isFinite() && bestFittedAmpMin > 0.0) {
            min(bestFittedAmpMin, (centeredResiduals.maxOrNull()!! - centeredResiduals.minOrNull()!!).coerceAtLeast(amplitudeMin))
        } else {
            amplitudeMin
        }

        if (bestPower <= 0.0 || !chi2.isFinite() || !effectiveAmpMin.isFinite() || confidenceSigma < 2.0 || effectiveAmpMin <= 0.05 || bestSuperPeriod > baselineDays || primaryPeriodDays / (bestSuperPeriod - primaryPeriodDays) !in 0.005..0.15) {
            return TtvCompanionAnalysis(
                primaryCandidateName = candidateName,
                primaryPeriodDays = primaryPeriodDays,
                primaryRadiusEarth = primaryRadiusEarth,
                ttvAmplitudeMinutes = effectiveAmpMin,
                superPeriodDays = bestSuperPeriod,
                estimatedCompanionPeriodDays = 0.0,
                estimatedCompanionMassEarth = 0.0,
                resonanceRatio = "Model TTV insuficient constrâns sau în afara domeniului 2:1",
                companionSemiMajorAxisAu = 0.0,
                companionEquilibriumTempK = 0.0,
                isCompanionInHabitableZone = false,
                confidenceSigma = confidenceSigma,
                observedTransits = observedTransits,
                isModelHypothesisDegenerate = true
            )
        }

        // Near 2:1 exterior MMR inversion (Lithwick, Xie & Wu 2012, ApJ 761:122):
        //   P_2 = 2 * P_1 * (1 + Delta)
        //   P_TTV = 1 / |2/P_2 - 1/P_1| = P_1 * (1 + Delta) / |Delta|  =>  Delta = P_1 / (P_TTV - P_1)
        val delta = primaryPeriodDays / (bestSuperPeriod - primaryPeriodDays)
        val companionPeriod = 2.0 * primaryPeriodDays * (1.0 + delta)

        // Circular-orbit Lithwick et al. (2012) Eq. 8 mass scaling (j = 2, |f| = 1.19):
        //   |V| = P_1 * (mu' / (pi * j^(2/3) * (j-1)^(1/3) * |Delta|)) * |f|
        //   => mu' = M_2 / M_* = (|V| / P_1) * pi * 2^(2/3) * |Delta| / 1.19
        val periodMinutes = primaryPeriodDays * 1440.0
        val laplaceF21 = 1.190
        val massRatio = (effectiveAmpMin / periodMinutes) * PI * 2.0.pow(2.0 / 3.0) * delta / laplaceF21
        val companionMassEarth = (massRatio * stellarMassSun * AstrophysicsConstants.M_SUN_IN_M_EARTH).coerceAtLeast(0.0)

        val companionSemiMajorAu = AstrophysicsConstants.semiMajorAxisAu(
            starMassSun = stellarMassSun,
            periodDays = companionPeriod
        )
        val teq = AstrophysicsConstants.equilibriumTempK(
            starTeffK = stellarTeffK,
            starRadiusSun = stellarRadiusSun,
            semiMajorAxisAu = companionSemiMajorAu
        )
        val inHz = AstrophysicsConstants.isInHabitableZone(
            starTeffK = stellarTeffK,
            starRadiusSun = stellarRadiusSun,
            semiMajorAxisAu = companionSemiMajorAu
        )

        return TtvCompanionAnalysis(
            primaryCandidateName = candidateName,
            primaryPeriodDays = primaryPeriodDays,
            primaryRadiusEarth = primaryRadiusEarth,
            ttvAmplitudeMinutes = effectiveAmpMin,
            superPeriodDays = bestSuperPeriod,
            estimatedCompanionPeriodDays = companionPeriod,
            estimatedCompanionMassEarth = companionMassEarth,
            resonanceRatio = "Ipoteză model ~2:1 MMR (Δ=${String.format(java.util.Locale.US, "%.3f", delta)}; degenerată masă–excentricitate, neconfirmată)",
            companionSemiMajorAxisAu = companionSemiMajorAu,
            companionEquilibriumTempK = teq,
            isCompanionInHabitableZone = inHz,
            confidenceSigma = confidenceSigma,
            observedTransits = observedTransits,
            isModelHypothesisDegenerate = true
        )
    }
}
