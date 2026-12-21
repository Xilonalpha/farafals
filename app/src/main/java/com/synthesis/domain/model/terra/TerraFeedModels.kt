package com.synthesis.domain.model.terra

enum class TerraFeedOrigin { LIVE, CACHE, LITERATURE, MODEL, ESTIMATE, UNAVAILABLE }

data class TerraFeedCoverage(
    val total: Int? = null,
    val shown: Int = 0,
    val origin: TerraFeedOrigin = TerraFeedOrigin.UNAVAILABLE,
    val acquiredAtUtc: String? = null,
    val scopeStartUtc: String? = null,
    val scopeEndUtc: String? = null,
    val invalidGeometryCount: Int = 0
)

data class TerraEarthquake(
    val id: String,
    val place: String?,
    val dateUtc: String?,
    val magnitude: Double?,
    val depthKm: Double?,
    val longitude: Double?,
    val latitude: Double?,
    val url: String?,
    val eventType: String? = null
)

data class EonetEvent(
    val title: String,
    val category: String,
    val date: String,
    val url: String,
    val id: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val isOpen: Boolean? = null,
    val closedAtUtc: String? = null,
    val sourceIds: List<String> = emptyList(),
    val sourceUrls: List<String> = emptyList(),
    val geometryType: String? = null,
    val verifiedGeometryCount: Int = 0,
    val invalidGeometryCount: Int = 0
)

data class TerraTimedScalar(val value: Double, val observedAtUtc: String, val platform: String? = null)
data class TerraAlertListing(val bulletinCount: Int, val latestIssuedAtUtc: String?)
data class TerraUsgsWindow(
    val fromUtc: String, val toUtc: String, val events: List<TerraEarthquake>, val pages: Int
) {
    val deepCount: Int get() = events.count { it.depthKm?.let { depth -> depth >= 300.0 } == true }
    val missingDepth: Int get() = events.count { it.depthKm == null }
}
data class TerraEonetWindow(val fromUtcDay: String, val toUtcDay: String, val events: List<EonetEvent>)
data class TerraMarineSample(
    val waveHeightM: Double?, val wavePeriodS: Double?, val sstCelsius: Double?,
    val currentVelocityMs: Double?, val modelTimestampUtc: String?, val latitude: Double?, val longitude: Double?
)

data class TerraFeed<T>(val value: T?, val origin: TerraFeedOrigin, val acquiredAtUtc: String? = null)
data class TerraFeedBatch(
    val usgs: TerraFeed<TerraUsgsWindow>, val eonet: TerraFeed<TerraEonetWindow>,
    val kp: TerraFeed<TerraTimedScalar>, val plasma: TerraFeed<TerraTimedScalar>,
    val alerts: TerraFeed<TerraAlertListing>
)
