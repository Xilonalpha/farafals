package com.synthesis.domain.model.exoplanet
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
