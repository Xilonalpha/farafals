package com.synthesis.domain.model

import java.util.UUID

enum class DiscoveryType {
    EXOPLANET_CANDIDATE,
    ATMOSPHERIC_BIOMARKER,
    STELLAR_ANOMALY,
    TECHNOSIGNATURE_CANDIDATE,
    DATA_PROCESSING_PIPELINE,
    /** SYN-194: Neutral statistical anomaly type avoiding unwarranted biomarker/exoplanet classification. */
    STATISTICAL_ANOMALY,
    /** SYN-124: Explicit fallback when persisted enum string cannot be recognized. */
    UNKNOWN
}

data class Discovery(
    val id: String = UUID.randomUUID().toString(),
    val investigationId: String = "",
    val title: String,
    val discoveryType: DiscoveryType = DiscoveryType.UNKNOWN,
    val patentabilityScore: Float = 0.0f,
    val noveltyScore: Float = 0.0f,
    val confidenceScore: Float = 0.0f,
    val impactScore: Float = 0.0f,
    val estimatedValueUsd: Double = 0.0,
    val description: String,
    val domains: List<String> = emptyList(),
    val recommendedActions: List<String> = emptyList(),
    val risks: List<String> = emptyList()
)
