package com.synthesis.domain.model.exoplanet

enum class MastBatchJobStatus(val label: String) {
    QUEUED("În Așteptare"),
    CATALOG_LOOKUP("Verificare Catalog TAP"),
    DOWNLOADING("Descărcare FITS"),
    ANALYZING("Analiză BLS"),
    COMPLETED("Finalizat"),
    FAILED("Eroare");

    val displayName: String get() = label
}

data class MastBatchJob(
    val id: String,
    val targetName: String,
    val mission: String = "TESS",
    val sectorOrQuarter: String? = null,
    val status: MastBatchJobStatus = MastBatchJobStatus.QUEUED,
    val statusMessage: String = "În așteptare",
    val progressFraction: Float = 0f,
    val isCandidateDiscovered: Boolean = false,
    val hasLightCurveProduct: Boolean = false,
    val candidatePeriodDays: Double? = null,
    val candidateDepthPpm: Double? = null,
    val candidateSnr: Double? = null,
    val bestTemplateName: String? = null,
    val bestTemplateConfidence: Double? = null,
    val result: PeriodicTransitDetectionResult? = null,
    val measuredCadences: Int = 0,
    val blsSde: Double? = null,
    val previewBtjdFlux: List<Pair<Double, Double>> = emptyList(),
    val signalReviews: List<MastBatchSignalReview> = emptyList(),
    val fitsSha256: String? = null,
    val fluxColumnUsed: String? = null,
    val requestedSpoCSector: Int? = null,
    val verifiedRosterKey: String? = null
)

data class MastBatchQueueSummary(
    val totalJobs: Int = 0,
    val queuedCount: Int = 0,
    val inProgressCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val candidatesDiscoveredCount: Int = 0,
    val totalPhotometricPointsAnalyzed: Long = 0,
    val averageExecutionTimeMs: Long = 0,
    val signalsForReview: Int = 0,
    val redetectedSignals: Int = 0
)

data class BatchPresetCampaign(
    val id: String,
    val title: String,
    val description: String,
    val targets: List<String>
)

enum class MastBatchSignalStatus(val requiresReview: Boolean) {
    KNOWN_CONFIRMED(false),
    KNOWN_TCE(false),
    POSSIBLE_ALIAS(true),
    CATALOG_INCOMPLETE(true),
    NO_MATCH_REVIEW(true)
}

data class MastBatchSignalReview(
    val pass: Int,
    val periodDays: Double,
    val epochBtjd: Double,
    val durationHours: Double,
    val status: MastBatchSignalStatus,
    val references: List<String>,
    val catalogLimitations: List<String>
)
