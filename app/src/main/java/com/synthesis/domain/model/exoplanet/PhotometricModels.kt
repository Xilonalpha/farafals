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

/** Contact coverage is distinct from detecting a dip or recovering a period. */
enum class TransitContactCoverage {
    UNVERIFIED,
    OUTSIDE_EXPECTED_WINDOW,
    PARTIAL_EXPECTED_WINDOW,
    EXPECTED_WINDOW_SAMPLED
}

/** An independently specified contact window, not derived from the detected box.
 * maximumGapDays is a declared sampling requirement, not a significance threshold.
 * Sampling a predicted window cannot prove the true physical contact times.
 */
data class ExpectedTransitWindow(
    val ingress: Double,
    val egress: Double,
    val timeScale: PhotometricTimeScale,
    val maximumGapDays: Double
)

data class PhotometricDataPoint(
    val minuteOffset: Double,
    val bjdTime: Double,
    val relativeFlux: Double,
    // SYN-502: Never fabricate a default 0.001 (1000 ppm) uncertainty when unmeasured.
    val fluxError: Double = Double.NaN
)

enum class PhotometricOrigin {
    UNKNOWN, OBSERVER_DECLARED_OWN_GROUND, TESS_ARCHIVE, TESS_MARKED_IMPORT, SYNTHETIC_MODEL
}

/** Source labels are gates, not external authentication of the observer's declaration. */
object PhotometryOriginPolicy {
    private val marks = Regex(
        """(?i)mast\s*:\s*tess|(?:^|[^A-Z0-9_])(?:BTJD|PDCSAP_FLUX(?:_ERR)?|SAP_FLUX(?:_ERR)?)(?:$|[^A-Z0-9_])|(?:TELESCOP|MISSION|ORIGIN)\s*[:=,]\s*['"]?\s*(?:NASA[/ ]+)?TESS\b"""
    )

    fun fromTabularImport(text: String, unit: ImportTimeUnit, declaresOwnGround: Boolean): PhotometricOrigin = when {
        unit == ImportTimeUnit.BTJD || marks.containsMatchIn(text) -> PhotometricOrigin.TESS_MARKED_IMPORT
        isArchivePhotometryJson(text) -> PhotometricOrigin.UNKNOWN
        declaresOwnGround -> PhotometricOrigin.OBSERVER_DECLARED_OWN_GROUND
        else -> PhotometricOrigin.UNKNOWN
    }

    fun hasTessEvidence(text: String): Boolean = marks.containsMatchIn(text)

    // Array-shaped Exoplanet Watch data has no verifiable acquisition
    // declaration; imported archive rows cannot be exported as own-ground.
    fun isArchivePhotometryJson(text: String): Boolean =
        text.trimStart('\uFEFF').trimStart().startsWith("[")
}

enum class PhotometricSourceIdentityStatus {
    NOT_ASSESSED, VISION_SOURCE_UNVERIFIED
}

/** A FITS OBJECT identifies the intended field, not the measured astrophysical source. */
data class PhotometricSourceIdentity(
    val status: PhotometricSourceIdentityStatus = PhotometricSourceIdentityStatus.NOT_ASSESSED,
    val intendedFitsObject: String? = null
) {
    val isUnverifiedVision: Boolean
        get() = status == PhotometricSourceIdentityStatus.VISION_SOURCE_UNVERIFIED || intendedFitsObject != null

    val effectiveStatus: PhotometricSourceIdentityStatus
        get() = if (isUnverifiedVision) PhotometricSourceIdentityStatus.VISION_SOURCE_UNVERIFIED else status

    companion object {
        fun fromVision(activeObject: String?, headerObject: String?): PhotometricSourceIdentity =
            PhotometricSourceIdentity(
                PhotometricSourceIdentityStatus.VISION_SOURCE_UNVERIFIED,
                activeObject?.takeIf { it.isNotBlank() } ?: headerObject?.takeIf { it.isNotBlank() }
            )
    }
}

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
    val archiveDataUri: String? = null,
    val photometricOrigin: PhotometricOrigin = PhotometricOrigin.UNKNOWN,
    val sourceIdentity: PhotometricSourceIdentity = PhotometricSourceIdentity()
) {
    // Never publish an intended FITS target as a measured source or planet host.
    val reportedCandidateName: String get() = if (sourceIdentity.isUnverifiedVision) "" else candidateName
    val reportedHostStar: String get() = if (sourceIdentity.isUnverifiedVision) "" else hostStar

    val isTessPhotometry: Boolean
        get() = photometricOrigin == PhotometricOrigin.TESS_ARCHIVE ||
            photometricOrigin == PhotometricOrigin.TESS_MARKED_IMPORT || archiveDataUri != null ||
            timeScale == PhotometricTimeScale.BTJD_APPROX || PhotometryOriginPolicy.hasTessEvidence(timeOriginNote)

    /** Contradictory declarations cannot write an own-ground label into even a generic export. */
    val effectivePhotometricOrigin: PhotometricOrigin
        get() = when {
            photometricOrigin == PhotometricOrigin.TESS_ARCHIVE -> PhotometricOrigin.TESS_ARCHIVE
            isTessPhotometry -> PhotometricOrigin.TESS_MARKED_IMPORT
            !isRealImportedData && dataPoints.isNotEmpty() || timeScale == PhotometricTimeScale.SYNTHETIC_BENCHMARK ->
                PhotometricOrigin.SYNTHETIC_MODEL
            else -> photometricOrigin
        }

    /** Positive acquisition declaration and site/instrument metadata are required, not absence of a URI. */
    val isGroundSubmissionEligible: Boolean
        get() = !sourceIdentity.isUnverifiedVision && isRealImportedData && effectivePhotometricOrigin == PhotometricOrigin.OBSERVER_DECLARED_OWN_GROUND &&
            dataPoints.isNotEmpty() &&
            listOf(observerName, observatoryLocation, telescopeSpecs, cameraModel).all { it.isNotBlank() }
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
    val isAstrophysicallyConfirmed: Boolean = false,
    // Search geometry only: brighter observed flanks do not establish true out-of-transit flux.
    val singleEventCoverage: String = "NOT_APPLICABLE",
    // Blind detection has no independently identified physical contacts.
    val contactCoverage: TransitContactCoverage = TransitContactCoverage.UNVERIFIED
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
    val fapMethodNote: String = "",
    // Conditional weight between the two supplied models, not a calibrated planet probability.
    val equalPriorBicWeightPercent: Double = Double.NaN,
    val logBicEvidenceProxyVsFlat: Double = Double.NaN,
)
