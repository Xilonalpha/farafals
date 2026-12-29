package com.synthesis.domain.model

import java.util.UUID

data class Investigation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val query: String,
    val status: InvestigationStatus,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sourcesConsulted: Int = 0,
    val anomaliesFound: Int = 0,
    val confidenceScore: Float = 0f
)

enum class InvestigationStatus {
    PENDING,
    ACTIVE,
    ANALYZING,
    CORRELATING,
    COMPLETED,
    FAILED,
    UNKNOWN
}

data class PossibleCause(
    val title: String,
    val probability: Float,
    val explanation: String,
    val description: String = title
)

data class DiscriminatingTest(
    val name: String,
    val description: String,
    val expectedOutcome: String = "",
    val estimatedTime: String = "",
    val status: String = "PROPOSED_NOT_EXECUTED"
)

enum class AnomalySeverity {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL,
    UNKNOWN
}

data class Anomaly(
    val id: String = UUID.randomUUID().toString(),
    val investigationId: String,
    val observationId: String,
    val expectedValue: Double,
    val observedValue: Double,
    val deviation: Double,
    val deviationPercent: Double,
    val anomalyScore: Double,
    val possibleCauses: List<PossibleCause> = emptyList(),
    val severity: AnomalySeverity = AnomalySeverity.MEDIUM,
    val deviationPercentDefined: Boolean = deviationPercent.isFinite()
)

enum class HypothesisStatus {
    PENDING,
    ACTIVE,
    TESTING,
    CONFIRMED,
    REFUTED
}

data class Hypothesis(
    val id: String = UUID.randomUUID().toString(),
    val investigationId: String,
    val title: String,
    val description: String,
    val confidence: Float = 0.5f,
    val evidenceCount: Int = 0,
    val contradictionCount: Int = 0,
    val discriminatingTests: List<DiscriminatingTest> = emptyList(),
    val status: HypothesisStatus = HypothesisStatus.PENDING
)

enum class NodeType {
    OBSERVATION,
    ANOMALY,
    HYPOTHESIS,
    EVIDENCE,
    CONCLUSION,
    SATELLITE,
    DATABASE,
    PAPER
}

enum class RelationshipType {
    SUPPORTS,
    CONTRADICTS,
    DERIVED_FROM,
    EXPLAINS,
    CORRELATED_WITH,
    CONFIRMED,
    WEAK,
    CONTRADICTION,
    UNVERIFIED
}

data class EvidenceNode(
    val id: String = UUID.randomUUID().toString(),
    val investigationId: String,
    val label: String,
    val type: NodeType,
    val source: String,
    val relationship: RelationshipType,
    val description: String,
    val timestamp: Long = System.currentTimeMillis(),
    val x: Float = 0f,
    val y: Float = 0f
)
