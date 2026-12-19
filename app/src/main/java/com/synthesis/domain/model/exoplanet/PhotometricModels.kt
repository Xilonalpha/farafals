package com.synthesis.domain.model.exoplanet

enum class PhotometricTimeScale(val label: String, val aavsoDateHeader: String) {
    BJD_TDB("BJD_TDB", "BJD_TDB"),
    BTJD_APPROX("BTJD (+2457000)", "BTJD_APPROX"),
    JD_TT_APPROX("JD_TT (geocentric approx.)", "JD_TT_APPROX"),
    RELATIVE_MINUTES("RELATIVE_MINUTES (uncalibrated epoch)", "RELATIVE_MIN"),
    SYNTHETIC_BENCHMARK("SYNTHETIC_MODEL_TIME", "SYNTHETIC")
}

enum class ImportTimeUnit(val label: String) {
    BJD_TDB("BJD_TDB (zile > 2400000)"),
    BTJD("TESS BTJD (BJD - 2457000)"),
    RELATIVE_MINUTES("Minute relative (fără epocă BJD)")
}

enum class TransitDetectionClass {
    NONE,
    SINGLE_EVENT_DIP,
    PERIODIC_CANDIDATE
}

data class PhotometricDataPoint(
    val minuteOffset: Double,
    val bjdTime: Double,
    val relativeFlux: Double,
    // SYN-502: Never fabricate a default 0.001 (1000 ppm) uncertainty when unmeasured.
    val fluxError: Double = Double.NaN
)

data class LiveObservationSession(
    val candidateName: String = "",
    val hostStar: String = "",
    val observerName: String = "",
    val aavsoObserverCode: String = "",
    val isRealImportedData: Boolean = false,
    val comparisonStarName: String = "",
    val comparisonStarMag: Double? = null,
    val checkStarName: String = "",
    val checkStarMag: Double? = null,
    val stellarRadiusSun: Double? = null,
    val dataPoints: List<PhotometricDataPoint> = emptyList(),
    val measuredDepthPpm: Double = 0.0,
    val measuredRadiusEarth: Double? = null,
    val signalToNoiseRatio: Double = 0.0,
    val observatoryLocation: String = "",
    val telescopeSpecs: String = "",
    val cameraModel: String = "",
    val filterBand: String = "",
    val calculatedMidTransitBjd: Double = 0.0,
    val expectedDurationMinutes: Double = 0.0,
    val chiSquaredPerDof: Double = 0.0,
    val chiSquaredPerDofNullable: Double? = chiSquaredPerDof.takeIf { it.isFinite() && it > 0.0 },
    val chiSquaredDegreesOfFreedom: Int = 0,
    val timeScale: PhotometricTimeScale = PhotometricTimeScale.RELATIVE_MINUTES,
    val timeOriginNote: String = "",
    val currentPhase: String = "Nicio sesiune fotometrică încărcată",
    // SYN-471: Standard magnitude conversion (refMag + deltaMag) is ONLY valid when relativeFlux is calibrated to F_target/F_comp (not self-normalized baseline ~1.0)
    val isInstrumentalFluxRatioCalibrated: Boolean = false,
    // SYN-475: Explicit AAVSO chart identifier (never fabricated from target name)
    val aavsoChartId: String = "",
    // SYN-479: Explicit validated detection flag (never inferred from tiny positive SNR=0.1 / depth=1 ppm)
    val isTransitDetected: Boolean = false,
    val archiveDataUri: String? = null
) {
    val isGroundSubmissionEligible: Boolean
        get() = isRealImportedData && archiveDataUri == null && dataPoints.isNotEmpty()
}

data class PeriodicTransitDetectionResult(
    val detectedPeriodDays: Double = 0.0,
    val transitDepthPpm: Double = 0.0,
    val transitDurationHours: Double = 0.0,
    val signalToNoiseRatio: Double = 0.0,
    val isTransitConfirmed: Boolean = false,
    val bestFitEpochBjd: Double = 0.0,
    val chiSquaredNu: Double = 0.0,
    val phaseFoldedPointsCount: Int = 0,
    val detectionClass: TransitDetectionClass = if (isTransitConfirmed) TransitDetectionClass.PERIODIC_CANDIDATE else TransitDetectionClass.NONE,
    val distinctTransitEpochsCount: Int = 0,
    val isSingleEventDetected: Boolean = detectionClass == TransitDetectionClass.SINGLE_EVENT_DIP,
    // SYN-503: Derive isPeriodicCandidate strictly from detectionClass so fields cannot diverge
    val isPeriodicCandidate: Boolean = detectionClass == TransitDetectionClass.PERIODIC_CANDIDATE,
    val detectedPeriodDaysNullable: Double? = detectedPeriodDays.takeIf { it.isFinite() && it > 0.0 },
    val bestFitEpochBjdNullable: Double? = bestFitEpochBjd.takeIf { it.isFinite() && it > 0.0 },
    val periodDays: Double = detectedPeriodDays,
    val snr: Double = signalToNoiseRatio,
    val isCandidate: Boolean = isPeriodicCandidate,
    val chiSquaredNuNullable: Double? = chiSquaredNu.takeIf { it.isFinite() && it > 0.0 },
    val timeScaleNote: String = "UNVERIFIED_EPOCH_SCALE",
    val noiseModelNote: String = "EMPIRICAL_MAD",
    val isAstrophysicallyConfirmed: Boolean = false
) {
    init {
        require(isSingleEventDetected == (detectionClass == TransitDetectionClass.SINGLE_EVENT_DIP)) {
            "Single-event flag contradicts detection class"
        }
        require(isCandidate == isPeriodicCandidate) { "Candidate alias contradicts detection class" }
        require(isPeriodicCandidate == (detectionClass == TransitDetectionClass.PERIODIC_CANDIDATE)) {
            "SYN-503: isPeriodicCandidate ($isPeriodicCandidate) cannot diverge from detectionClass ($detectionClass)"
        }
    }
}

data class TemplateMatchScore(
    val template: StellarLightCurveTemplate? = null,
    val reducedChiSquared: Double = 0.0,
    val crossCorrelation: Double = 0.0,
    val bayesPosteriorProbability: Double = 0.0,
    val confidencePercent: Double = 0.0,
    val morphologyVerdict: String = "",
    val diagnosticNotes: String = "",
    val isBestMatch: Boolean = false,
    val templateName: String = template?.name ?: "",
    val matchScorePercent: Float = confidencePercent.toFloat(),
    val correlationCoefficient: Double = crossCorrelation,
    val description: String = diagnosticNotes
)

data class BayesianUncertaintyMetrics(
    val periodErrorDays: Double = Double.NaN,
    val radiusErrorEarth: Double = Double.NaN,
    val depthErrorPpm: Double = Double.NaN,
    val posteriorProbabilityPercent: Double = Double.NaN,
    val medianConfidence: Double = posteriorProbabilityPercent,
    val plusError1Sigma: Double = Double.NaN,
    val minusError1Sigma: Double = Double.NaN,
    val bayesFactorVsFlat: Double = Double.NaN,
    val falseAlarmProbabilityFap: Double = Double.NaN,
    val timingErrorDays: Double = Double.NaN,
    val isPeriodIdentifiable: Boolean = false,
    val rawBicPosteriorPercent: Double = posteriorProbabilityPercent,
    val consistencyAdjustedScorePercent: Double = posteriorProbabilityPercent,
    val fapTrialsAssumed: Int = 0,
    val fapMethodNote: String = ""
)
