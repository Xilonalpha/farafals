package com.synthesis.domain.model.exoplanet

data class MonoTransitCandidate(
    val ticId: String,
    val candidateName: String,
    val sector: String,
    val epochBtjd: Double?,
    val transitDurationHours: Double,
    val transitDepthPpm: Double,
    val stellarTeffK: Double,
    val stellarRadiusSun: Double,
    val stellarMassSun: Double,
    val stellarDistancePc: Double?,
    val apparentMagV: Double?,
    val impactParameter: Double = 0.0,
    val planetRadiusEarth: Double,
    /** Apoastron short-arc scenario at the assumed eccentricity cap; not a measured period. */
    val minimumPeriodDays: Double,
    val circularEstimatedPeriodDays: Double,
    val semiMajorAxisAu: Double,
    val stellarInsolationEarth: Double,
    val equilibriumTempK: Double,
    val isHabitableZone: Boolean,
    val earthSimilarityIndex: Float?,
    val detectionNotes: String,
    val enteredManually: Boolean = false,
    val sourceCitation: String? = null,
    val sourceUrl: String? = null,
    val circularGeometryDurationRelativeDifference: Double? = null,
    val habitableZoneScreeningStatus: String = "UNKNOWN",
    val apoastronScenarioClearsPhotosphere: Boolean = false,
    val uncertaintyStatus: String = "NO_PROPAGATED_UNCERTAINTY",
    val lowerPeriodBoundAssumptions: String = "Estimare inferioară sub ipoteza e ≤ 0.25, viteză proiectată constantă și tranzit la apoastru. Referința circulară nu este limită superioară."
)

data class TtvObservedTransit(
    val epochIndex: Int,
    val bjdTransitMidpoint: Double,
    val timingResidualMinutes: Double,
    val timingErrorMinutes: Double = 1.5
)

data class TtvCompanionAnalysis(
    val primaryCandidateName: String,
    val primaryPeriodDays: Double,
    val primaryRadiusEarth: Double,
    val ttvAmplitudeMinutes: Double,
    val superPeriodDays: Double,
    val estimatedCompanionPeriodDays: Double,
    val estimatedCompanionMassEarth: Double,
    val resonanceRatio: String,
    val companionSemiMajorAxisAu: Double,
    val companionEquilibriumTempK: Double,
    val isCompanionInHabitableZone: Boolean,
    val confidenceSigma: Double,
    val observedTransits: List<TtvObservedTransit>,
    val theoreticalExplanation: String = "Ipoteză de model analitic ~2:1 MMR (Lithwick et al. 2012); degenerată în masă–excentricitate–ordin de rezonanță, nu confirmă existența companionului.",
    val isModelHypothesisDegenerate: Boolean = true,
    val modelAssumptions: String = "Orbită circulară coplanară, rezonanță exterioară presupusă 2:1 (j=2, |f|=1.19), fără incertitudine de excentricitate liberă",
    val linearEphemerisChiSquared: Double? = null,
    val scannedPeriodDeltaChiSquared: Double? = null // Descriptive improvement after searching; not a calibrated FAP.
) {
    val companionHabitableZone: Boolean get() = isCompanionInHabitableZone
}

data class AtmosphericCharacterizationScore(
    val candidateName: String,
    val ticId: String,
    val planetRadiusEarth: Double,
    val planetMassEarth: Double,
    val equilibriumTempK: Double,
    val stellarRadiusSun: Double,
    val jMagnitude: Double,
    val kMagnitude: Double?,
    val tsmScore: Double,
    val esmScore: Double?,
    val atmosphericScaleHeightKm: Double,
    val transitFeatureAmplitudePpm: Double,
    val thresholdRelativeIndex: Double, // Threshold-normalized screening index (0..100%), NOT an empirical population percentile
    val jwstRecommendation: String,
    val isMassEstimated: Boolean = false,
    val massProvenance: String? = null,
    val massUncertaintyUpperEarth: Double? = null,
    val massUncertaintyLowerEarth: Double? = null,
    val rankingScopeNote: String? = null,
    val isInputValid: Boolean = true,
    val validationError: String? = null
)

data class NeglectedJewelTarget(
    val candidateName: String,
    val ticId: String,
    val yearsInBacklog: Double,
    val snr: Double,
    val periodDays: Double,
    val planetRadiusEarth: Double,
    val stellarMag: Double,
    val esi: Float,
    val whyNasaIgnoredIt: String,
    val validationPath: String
)

/** Kempton 2018 Fig. 5 screening, with half-open radius bins at boundaries. */
fun tsmScreeningTier(radius: Double, tsm: Double): String = when {
    !radius.isFinite() || radius <= 0.0 || !tsm.isFinite() || tsm <= 0.0 -> "DATE INVALIDE"
    radius >= 10.0 -> "ÎN AFARA EȘANTIONULUI KEMPTON"
    radius < 1.5 -> if (tsm > 10.0) "TIER 1 TERRESTRIAL" else "SUB-PRAG"
    tsm > 90.0 -> "TIER 1 GOLD"
    tsm >= 45.0 -> "TIER 2 SILVER (intern)"
    tsm >= 15.0 -> "TIER 3 BRONZE (intern)"
    else -> "SUB-PRAG"
}
