package com.synthesis.data.local.mapper

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.synthesis.data.local.entity.AnomalyEntity
import com.synthesis.data.local.entity.DiscoveryEntity
import com.synthesis.data.local.entity.EvidenceNodeEntity
import com.synthesis.data.local.entity.HypothesisEntity
import com.synthesis.data.local.entity.InvestigationEntity
import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.domain.model.*

// Investigation
fun InvestigationEntity.toDomain(): Investigation = Investigation(
    id = id,
    title = title,
    query = query,
    // SYN-123: Safe fallback to UNKNOWN instead of throwing or defaulting to ACTIVE
    status = runCatching { InvestigationStatus.valueOf(status) }.getOrDefault(InvestigationStatus.UNKNOWN),
    sourcesConsulted = sourcesConsulted,
    anomaliesFound = anomaliesFound,
    confidenceScore = confidenceScore,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun Investigation.toEntity(): InvestigationEntity = InvestigationEntity(
    id = id,
    title = title,
    query = query,
    status = status.name,
    sourcesConsulted = sourcesConsulted,
    anomaliesFound = anomaliesFound,
    confidenceScore = confidenceScore,
    createdAt = createdAt,
    updatedAt = updatedAt
)

// Observation
private fun provenFrame(raw: String?, latitude: Double, longitude: Double): String =
    when {
        latitude !in -90.0..90.0 -> "UNKNOWN"
        raw.equals("ICRS", ignoreCase = true) && longitude >= 0.0 && longitude < 360.0 -> "ICRS"
        raw.equals("WGS84", ignoreCase = true) && longitude in -180.0..180.0 -> "WGS84"
        else -> "UNKNOWN"
    }

fun ObservationEntity.toDomain(): Observation {
    val obsType = runCatching { ObservationType.valueOf(observationType) }.getOrDefault(ObservationType.HISTORICAL)
    val role = timeRole?.let { runCatching { ObservationTimeRole.valueOf(it) }.getOrNull() }
        ?.takeIf { timestamp > 0L } ?: ObservationTimeRole.UNKNOWN
    val knownUncertainty = reportedUncertainty?.takeIf { it.isFinite() && it >= 0f }
    return Observation(
        id = id,
        investigationId = investigationId,
        sourceId = sourceId,
        sourceName = sourceName,
        entity = entity,
        timestamp = timestamp, // Legacy numeric value is retained, not relabeled as an event time.
        location = if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            GeoLocation(latitude, longitude, altitude?.takeIf(Double::isFinite),
                provenFrame(coordinateFrame, latitude, longitude))
        } else null,
        measurement = Measurement(value = value, unit = unit, expectedValue = expectedValue, deviation = deviation),
        rawData = rawData,
        normalizedData = normalizedData,
        uncertainty = knownUncertainty ?: Float.NaN,
        observationType = obsType,
        timestampIsEventTime = role == ObservationTimeRole.OBSERVED_EVENT,
        uncertaintyKnown = knownUncertainty != null,
        fetchedAtMs = retrievedAtMs?.takeIf { it > 0L } ?: 0L,
        timeRole = role,
    )
}

fun Observation.toEntity(): ObservationEntity {
    val knownUncertainty = uncertainty.takeIf { uncertaintyKnown && it.isFinite() && it >= 0f }
    val role = when {
        timestamp <= 0L -> ObservationTimeRole.UNKNOWN
        timeRole == ObservationTimeRole.OBSERVED_EVENT && !timestampIsEventTime -> ObservationTimeRole.UNKNOWN
        else -> timeRole
    }
    return ObservationEntity(
        id = id,
        investigationId = investigationId,
        sourceId = sourceId,
        sourceName = sourceName,
        entity = entity,
        timestamp = timestamp,
        latitude = location?.latitude,
        longitude = location?.longitude,
        altitude = location?.altitude,
        value = measurement.value,
        unit = measurement.unit,
        expectedValue = measurement.expectedValue,
        deviation = measurement.deviation,
        rawData = rawData,
        normalizedData = normalizedData,
        uncertainty = knownUncertainty ?: 0f, // Legacy NOT NULL column; consumers must use the nullable evidence field.
        observationType = observationType.name,
        timeRole = role.name,
        coordinateFrame = location?.let { provenFrame(it.coordinateFrame, it.latitude, it.longitude) },
        reportedUncertainty = knownUncertainty,
        retrievedAtMs = fetchedAtMs.takeIf { it > 0L },
    )
}

// Anomaly
private val gson = Gson()
private val possibleCauseType = object : TypeToken<List<PossibleCause>>() {}.type
private val discriminatingTestType = object : TypeToken<List<DiscriminatingTest>>() {}.type
private val stringListType = object : TypeToken<List<String>>() {}.type

fun AnomalyEntity.toDomain(): Anomaly = Anomaly(
    id = id,
    investigationId = investigationId,
    observationId = observationId,
    expectedValue = expectedValue,
    observedValue = observedValue,
    deviation = deviation,
    deviationPercent = deviationPercent ?: Double.NaN,
    anomalyScore = anomalyScore.toDouble(),
    possibleCauses = runCatching { gson.fromJson<List<PossibleCause>>(possibleCauses, possibleCauseType) }.getOrNull() ?: emptyList(),
    severity = runCatching { AnomalySeverity.valueOf(severity) }.getOrDefault(AnomalySeverity.UNKNOWN),
    deviationPercentDefined = deviationPercent?.isFinite() == true
)

fun Anomaly.toEntity(): AnomalyEntity = AnomalyEntity(
    id = id,
    investigationId = investigationId,
    observationId = observationId,
    expectedValue = expectedValue,
    observedValue = observedValue,
    deviation = deviation,
    deviationPercent = deviationPercent.takeIf { deviationPercentDefined && it.isFinite() },
    anomalyScore = anomalyScore.toFloat(),
    possibleCauses = gson.toJson(possibleCauses),
    severity = severity.name
)

// Hypothesis
fun HypothesisEntity.toDomain(): Hypothesis = Hypothesis(
    id = id,
    investigationId = investigationId,
    title = title,
    description = description,
    confidence = confidence,
    evidenceCount = evidenceCount,
    contradictionCount = contradictionCount,
    discriminatingTests = runCatching { gson.fromJson<List<DiscriminatingTest>>(discriminatingTests, discriminatingTestType) }.getOrNull() ?: emptyList(),
    status = runCatching { HypothesisStatus.valueOf(status) }.getOrDefault(HypothesisStatus.PENDING)
)

fun Hypothesis.toEntity(): HypothesisEntity = HypothesisEntity(
    id = id,
    investigationId = investigationId,
    title = title,
    description = description,
    confidence = confidence,
    evidenceCount = evidenceCount,
    contradictionCount = contradictionCount,
    discriminatingTests = gson.toJson(discriminatingTests),
    status = status.name
)

// EvidenceNode
fun EvidenceNodeEntity.toDomain(): EvidenceNode = EvidenceNode(
    id = id,
    investigationId = investigationId,
    label = label,
    type = runCatching { NodeType.valueOf(type) }.getOrDefault(NodeType.EVIDENCE),
    source = source,
    relationship = runCatching { RelationshipType.valueOf(relationship) }.getOrDefault(RelationshipType.UNVERIFIED),
    description = description,
    timestamp = timestamp,
    x = x,
    y = y
)

fun EvidenceNode.toEntity(): EvidenceNodeEntity = EvidenceNodeEntity(
    id = id,
    investigationId = investigationId,
    label = label,
    type = type.name,
    source = source,
    relationship = relationship.name,
    description = description,
    timestamp = timestamp,
    x = x,
    y = y
)

// Discovery — SYN-124, SYN-326, SYN-327: Lossless round-trip for domains, recommendedActions, risks, and UNKNOWN fallback
fun DiscoveryEntity.toDomain(): Discovery = Discovery(
    id = id,
    investigationId = investigationId,
    title = title,
    discoveryType = runCatching { DiscoveryType.valueOf(discoveryType) }.getOrDefault(DiscoveryType.UNKNOWN),
    patentabilityScore = patentabilityScore,
    noveltyScore = noveltyScore,
    confidenceScore = confidenceScore,
    impactScore = impactScore,
    estimatedValueUsd = estimatedValueUsd.toDouble(),
    description = description,
    domains = runCatching { gson.fromJson<List<String>>(domainsJson, stringListType) }.getOrNull() ?: emptyList(),
    recommendedActions = runCatching { gson.fromJson<List<String>>(recommendedActionsJson, stringListType) }.getOrNull() ?: emptyList(),
    risks = runCatching { gson.fromJson<List<String>>(risksJson, stringListType) }.getOrNull() ?: emptyList()
)

fun Discovery.toEntity(): DiscoveryEntity = DiscoveryEntity(
    id = id,
    investigationId = investigationId,
    title = title,
    description = description,
    discoveryType = discoveryType.name,
    noveltyScore = noveltyScore,
    confidenceScore = confidenceScore,
    impactScore = impactScore,
    commercialScore = if (estimatedValueUsd > 0.0) patentabilityScore.coerceIn(0f, 1f) else 0f,
    patentabilityScore = patentabilityScore,
    estimatedValueUsd = estimatedValueUsd.toLong(),
    supportingEvidenceJson = "[]",
    domainsJson = gson.toJson(domains),
    sourceIdsJson = "[]",
    hiddenPatternJson = "{}",
    recommendedActionsJson = gson.toJson(recommendedActions),
    risksJson = gson.toJson(risks)
)
