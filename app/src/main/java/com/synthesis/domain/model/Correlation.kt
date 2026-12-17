package com.synthesis.domain.model

enum class CorrelationType {
    TEMPORAL,
    SPATIAL,
    STATISTICAL,
    CAUSAL
}

data class Correlation(
    val id: String,
    val investigationId: String,
    val sourceA: String,
    val sourceB: String,
    val correlationType: CorrelationType,
    val strength: Float,
    val description: String,
    val causalityEstablished: Boolean = false,
    val domains: List<String> = emptyList()
)
