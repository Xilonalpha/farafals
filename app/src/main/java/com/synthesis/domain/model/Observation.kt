package com.synthesis.domain.model

data class Observation(
    val id: String,
    val investigationId: String,
    val sourceId: String,
    val sourceName: String,
    val entity: String,
    val timestamp: Long,
    val location: GeoLocation?,
    val measurement: Measurement,
    val rawData: String,
    val normalizedData: String,
    val uncertainty: Float,
    val observationType: ObservationType,
    /**
     * SYN-039, SYN-053: True only when [timestamp] represents an actual event/observation/publication
     * epoch from the upstream dataset. False when only a local fetch timestamp was available (excluded
     * from temporal coincidence and time-aligned correlation).
     */
    val timestampIsEventTime: Boolean = true,
    /**
     * SYN-061: True only when [uncertainty] is a real reported/derived uncertainty rather than unknown.
     */
    val uncertaintyKnown: Boolean = true,
    /** SYN-053: Fetch wall-clock timestamp kept distinct from physical event time. */
    val fetchedAtMs: Long = 0L,
    val timeRole: ObservationTimeRole = if (timestampIsEventTime) ObservationTimeRole.OBSERVED_EVENT
        else ObservationTimeRole.UNKNOWN,
)

/** Distinguishes observation/event times from source records, model dates and unknown provenance. */
enum class ObservationTimeRole {
    UNKNOWN, OBSERVED_EVENT, MODEL_VALIDITY, MODEL_PREDICTION, CATALOG_EPOCH, PUBLICATION, AGGREGATE_PERIOD
}

data class GeoLocation(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double? = null,
    /**
     * SYN-058, SYN-067, SYN-224: Explicit coordinate frame ("WGS84" geographic vs "ICRS" celestial RA/Dec).
     * Geodesic Earth km distances are valid ONLY for WGS84 coordinates.
     */
    val coordinateFrame: String = "WGS84"
)

data class Measurement(
    val value: Double,
    val unit: String,
    val expectedValue: Double? = null,
    val deviation: Double? = null
)

enum class ObservationType {
    ASTRONOMICAL, ATMOSPHERIC, GEOLOGICAL, BIOLOGICAL, SATELLITE, HISTORICAL
}
