package com.synthesis.domain.model.spark

data class SparkStageInfo(
    val stageNumber: Int,
    val stageName: String,
    val durationMs: Long,
    val description: String
)

data class SparkPartitionTelemetry(
    val partitionId: Int,
    val cadenceCount: Int,
    val localRmsNoise: Double,
    val outliersRejected: Int
)

enum class SparkPhaseUnit {
    ORBITAL_CYCLES,
    HOURS
}

data class SparkExecutionReport(
    val ticId: String,
    val totalCadences: Int,
    val partitionCount: Int,
    val throughputCadencesPerSec: Double,
    val executionDurationMs: Long,
    val speedupFactor: Double, // Concurrency factor (sum worker time / wall time), NOT benchmarked serial speedup
    val bestPeriodDays: Double, // Caller-supplied folding period (box search fits phase & duration at supplied period)
    val transitDepthPpm: Double,
    val signalToNoise: Double,
    val transitDurationHours: Double,
    val stages: List<SparkStageInfo>,
    val partitions: List<SparkPartitionTelemetry>,
    val isDistributedSuccess: Boolean,
    val isTransitDetected: Boolean = false, // No calibrated transit verdict from this exploratory fit.
    val concurrencyFactor: Double = speedupFactor,
    val suppliedFoldingPeriodDays: Double? = bestPeriodDays.takeIf { it > 0.0 },
    val phaseUnitUsed: SparkPhaseUnit = SparkPhaseUnit.ORBITAL_CYCLES,
    val provenance: com.synthesis.domain.model.xilon.DvtPhotometryProvenance? = null,
    val fittedCenterCycles: Double? = null
)
