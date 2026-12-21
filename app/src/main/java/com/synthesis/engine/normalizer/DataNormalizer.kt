package com.synthesis.engine.normalizer

import com.synthesis.domain.model.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

@Singleton
class DataNormalizer @Inject constructor() {

    data class NormalizedRecord(
        val id: String,
        val entity: String,
        val timestamp: Long,
        val location: GeoLocation?,
        val measurement: Double,
        val unit: String,
        /**
         * Absolute measurement uncertainty in the same physical unit as [measurement],
         * or Float.NaN when upstream uncertainty is unknown (SYN-067).
         */
        val uncertainty: Float,
        val source: String,
        val observationType: ObservationType,
        val uncertaintyIsRelative: Boolean = false,
        val timestampIsEventTime: Boolean = false,
        val fetchedAtMs: Long? = null,
        val timeRole: ObservationTimeRole = ObservationTimeRole.UNKNOWN,
    )

    /**
     * SYN-067, SYN-224:
     * - Standardizes physical units WITHOUT collapsing distinct magnitude scales (ML, mb, Ms, Mw,
     *   generic seismic magnitude, astronomical apparent/TESS magnitudes) into Mw.
     * - Scales absolute measurement uncertainties consistently when converting °F -> °C (×5/9)
     *   and hPa -> kPa (×1/10).
     */
    fun normalize(observation: Observation): NormalizedRecord {
        val origUnit = standardizeUnit(observation.measurement.unit, observation.observationType)
        val rawUnc = if (observation.uncertaintyKnown && observation.uncertainty.isFinite() && observation.uncertainty >= 0f) {
            observation.uncertainty
        } else {
            Float.NaN
        }

        val (normVal, normUnit, normUnc) = when (origUnit) {
            "°F" -> Triple(
                (observation.measurement.value - 32.0) * (5.0 / 9.0),
                "°C",
                if (rawUnc.isFinite()) (rawUnc * (5.0 / 9.0)).toFloat() else Float.NaN
            )
            "hPa" -> Triple(
                observation.measurement.value / 10.0,
                "kPa",
                if (rawUnc.isFinite()) (rawUnc / 10.0).toFloat() else Float.NaN
            )
            else -> Triple(observation.measurement.value, origUnit, rawUnc)
        }

        return NormalizedRecord(
            id = observation.id,
            entity = observation.entity,
            timestamp = observation.timestamp,
            location = observation.location,
            measurement = normVal,
            unit = normUnit,
            uncertainty = normUnc,
            source = observation.sourceName,
            observationType = observation.observationType,
            timestampIsEventTime = observation.timestampIsEventTime,
            fetchedAtMs = observation.fetchedAtMs.takeIf { it > 0L },
            timeRole = observation.timeRole,
        )
    }

    fun normalizeBatch(observations: List<Observation>): List<NormalizedRecord> {
        return observations.map { normalize(it) }
    }

    /**
     * SYN-224: Preserve distinct seismic magnitude scales (Mw, ML, mb, Ms, generic magnitude)
     * and never convert astronomical magnitudes or millibars ambiguously without domain context.
     */
    internal fun standardizeUnit(unit: String, observationType: ObservationType = ObservationType.GEOLOGICAL): String {
        val trimmed = unit.trim()
        return when (trimmed) {
            "days", "day", "d" -> "days"
            "hours", "hour", "h" -> "hours"
            "km", "kilometers", "kilometer" -> "km"
            "m", "meters", "meter" -> "m"
            "deg", "degrees", "degree" -> "deg"
            "Mw" -> "Mw"
            "ML" -> "ML"
            "Ms" -> "Ms"
            "mb" -> if (observationType == ObservationType.ATMOSPHERIC) "hPa" else "mb"
            "magnitude", "mag" -> if (observationType == ObservationType.ASTRONOMICAL) "mag" else "magnitude"
            "Tmag", "tmag" -> "Tmag"
            "Gmag", "gmag" -> "Gmag"
            "Vmag", "vmag" -> "Vmag"
            "celsius", "Celsius", "°C" -> "°C"
            "fahrenheit", "Fahrenheit", "°F" -> "°F"
            "hPa", "millibar", "mbar" -> "hPa"
            "kPa" -> "kPa"
            "%", "percent", "percentage" -> "%"
            "m/s", "mps", "meters per second" -> "m/s"
            else -> trimmed
        }
    }

    fun formatTimestamp(timestamp: Long): String {
        return DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(timestamp))
    }

    /**
     * SYN-058: Computes great-circle distance in km strictly for WGS84 geographic coordinates.
     * Returns Double.NaN if either location is in a celestial frame (e.g. ICRS) or out of domain,
     * preventing accidental mixing of celestial RA/Dec with terrestrial WGS84 coordinates.
     */
    fun calculateDistance(loc1: GeoLocation, loc2: GeoLocation): Double {
        if (!loc1.coordinateFrame.equals("WGS84", ignoreCase = true) ||
            !loc2.coordinateFrame.equals("WGS84", ignoreCase = true)
        ) {
            return Double.NaN
        }
        if (!loc1.latitude.isFinite() || !loc1.longitude.isFinite() ||
            !loc2.latitude.isFinite() || !loc2.longitude.isFinite() ||
            loc1.latitude !in -90.0..90.0 || loc2.latitude !in -90.0..90.0 ||
            loc1.longitude !in -180.0..180.0 || loc2.longitude !in -180.0..180.0
        ) {
            return Double.NaN
        }
        val earthRadiusKm = 6371.0
        val lat1 = Math.toRadians(loc1.latitude)
        val lat2 = Math.toRadians(loc2.latitude)
        val dLat = Math.toRadians(loc2.latitude - loc1.latitude)
        val dLon = Math.toRadians(loc2.longitude - loc1.longitude)

        val a = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        val aClamped = a.coerceIn(0.0, 1.0)
        val c = 2.0 * atan2(sqrt(aClamped), sqrt(1.0 - aClamped))
        return earthRadiusKm * c
    }

    /**
     * SYN-058: Celestial angular separation in degrees for ICRS (RA, Dec) positions.
     * In GeoLocation for ICRS, latitude = Dec [-90, 90] deg and longitude = RA [0, 360) deg.
     */
    fun calculateAngularSeparationDeg(loc1: GeoLocation, loc2: GeoLocation): Double {
        if (!loc1.coordinateFrame.equals("ICRS", ignoreCase = true) ||
            !loc2.coordinateFrame.equals("ICRS", ignoreCase = true)
        ) {
            return Double.NaN
        }
        if (!loc1.latitude.isFinite() || !loc1.longitude.isFinite() ||
            !loc2.latitude.isFinite() || !loc2.longitude.isFinite() ||
            loc1.latitude !in -90.0..90.0 || loc2.latitude !in -90.0..90.0 ||
            loc1.longitude < 0.0 || loc1.longitude >= 360.0 ||
            loc2.longitude < 0.0 || loc2.longitude >= 360.0
        ) {
            return Double.NaN
        }
        val dec1 = Math.toRadians(loc1.latitude)
        val dec2 = Math.toRadians(loc2.latitude)
        val dDec = dec2 - dec1
        val dRa = Math.toRadians(loc2.longitude - loc1.longitude)
        val a = sin(dDec / 2).pow(2) + cos(dec1) * cos(dec2) * sin(dRa / 2).pow(2)
        val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))
        return Math.toDegrees(c)
    }
}
