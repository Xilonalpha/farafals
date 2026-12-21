package com.synthesis.domain.model.spark

data class SparkStageInfo(
    val stageNumber: Int,
    val stageName: String,
    val durationMs: Long,
    val description: String
)

enum class SparkPhaseUnit { ORBITAL_CYCLES, HOURS }

enum class SparkFitStatus {
    AVAILABLE, PERIOD_UNAVAILABLE, NOT_ENOUGH_VALID_CADENCES, NO_ESTIMABLE_BOX
}

data class SparkBoxEstimate(
    val centerCycles: Double,
    val depthPpm: Double,
    val empiricalSignalToNoise: Double,
    val durationHours: Double,
)

data class SparkExecutionReport(
    val ticId: String,
    val totalCadences: Int,
    val durationBandsEvaluated: Int,
    val throughputCadencesPerSec: Double,
    val executionDurationMs: Long,
    val concurrencyFactor: Double, // worker time / wall time, not measured speedup
    val suppliedFoldingPeriodDays: Double?,
    val stages: List<SparkStageInfo>,
    val phaseUnitUsed: SparkPhaseUnit,
    val provenance: com.synthesis.domain.model.xilon.DvtPhotometryProvenance?,
    val status: SparkFitStatus,
    val box: SparkBoxEstimate?,
) {
    init { require((status == SparkFitStatus.AVAILABLE) == (box != null)) }
    val isTransitDetected: Boolean get() = false // A fixed-period exploratory fit is never an independent detection.
}
