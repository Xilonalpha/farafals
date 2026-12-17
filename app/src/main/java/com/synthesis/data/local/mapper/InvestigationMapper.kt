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
private val celestialSourceIds = setOf("gaia", "simbad", "vizier", "exoplanet_archive", "mast_exo")

fun ObservationEntity.toDomain(): Observation {
    val obsType = runCatching { ObservationType.valueOf(observationType) }.getOrDefault(ObservationType.HISTORICAL)
    val frame = if (sourceId.lowercase() in celestialSourceIds || normalizedData.contains("ICRS", ignoreCase = true)) {
        "ICRS"
    } else {
        "WGS84"
    }
    val fetchedAt = Regex("\\[FETCHED_AT_MS=(\\d+)\\]").findAll(normalizedData).lastOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val hasVerifiedEventTime = timestamp > 0L && !normalizedData.contains("EVENT_TIME_UNKNOWN")
    val hasKnownUnc = uncertainty.isFinite() && uncertainty >= 0f && !normalizedData.contains("[UNCERTAINTY_UNKNOWN]")
    return Observation(
        id = id,
        investigationId = investigationId,
        sourceId = sourceId,
        sourceName = sourceName,
        entity = entity,
        timestamp = timestamp,
        location = if (latitude != null && longitude != null) {
            GeoLocation(latitude = latitude, longitude = longitude, altitude = altitude, coordinateFrame = frame)
        } else null,
        measurement = Measurement(
            value = value,
            unit = unit,
            expectedValue = expectedValue,
            deviation = deviation
        ),
        rawData = rawData,
        normalizedData = normalizedData,
        uncertainty = uncertainty,
        observationType = obsType,
        timestampIsEventTime = hasVerifiedEventTime,
        uncertaintyKnown = hasKnownUnc,
        fetchedAtMs = fetchedAt
    )
}

fun Observation.toEntity(): ObservationEntity {
    val taggedNormalized = buildString {
        append(normalizedData.replace(Regex("\\[FETCHED_AT_MS=\\d+\\]"), ""))
        if (fetchedAtMs > 0L) append(" [FETCHED_AT_MS=$fetchedAtMs]")
        if (!timestampIsEventTime && !normalizedData.contains("EVENT_TIME_UNKNOWN")) {
            append(" [EVENT_TIME_UNKNOWN]")
        }
        if ((!uncertaintyKnown || !uncertainty.isFinite() || uncertainty < 0f) && !normalizedData.contains("[UNCERTAINTY_UNKNOWN]")) {
            append(" [UNCERTAINTY_UNKNOWN]")
        }
        if (location?.coordinateFrame.equals("ICRS", ignoreCase = true) && !normalizedData.contains("ICRS", ignoreCase = true)) {
            append(" [ICRS]")
        }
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
        normalizedData = taggedNormalized,
        uncertainty = if (uncertaintyKnown && uncertainty.isFinite() && uncertainty >= 0f) uncertainty else 0f, // Unknown flag is persisted above; SQLite NOT NULL cannot safely store NaN.
        observationType = observationType.name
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
    severity = runCatching { AnomalySeverity.valueOf(severity) }.getOrDefault(AnomalySeverity.MEDIUM),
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
