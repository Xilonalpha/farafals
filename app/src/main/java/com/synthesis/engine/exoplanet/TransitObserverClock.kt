package com.synthesis.engine.exoplanet

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class TransitObserverPreset(val label: String, val lat: Double, val lon: Double, val zoneId: String)

internal val transitObserverPresets = listOf(
    TransitObserverPreset("București", 44.4268, 26.1025, "Europe/Bucharest"),
    TransitObserverPreset("Cluj-Napoca", 46.7712, 23.6236, "Europe/Bucharest"),
    TransitObserverPreset("Timișoara", 45.7489, 21.2087, "Europe/Bucharest"),
    TransitObserverPreset("Iași", 47.1585, 27.6014, "Europe/Bucharest"),
    TransitObserverPreset("Brașov", 45.6579, 25.6012, "Europe/Bucharest"),
)

internal fun transitObserverZone(label: String, lat: Double, lon: Double): ZoneId =
    ZoneId.of(transitObserverPresets.firstOrNull {
        it.label == label && it.lat == lat && it.lon == lon
    }?.zoneId ?: "UTC")

internal fun parseObserverZone(text: String): ZoneId? {
    val id = text.trim().ifEmpty { "UTC" }
    return if (id == "UTC" || ('/' in id && id in ZoneId.getAvailableZoneIds())) ZoneId.of(id) else null
}

internal fun parseObserverCoordinates(latText: String, lonText: String): Pair<Double, Double>? {
    val lat = latText.trim().replace(',', '.').toDoubleOrNull() ?: return null
    val lon = lonText.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
}

private val observerClockFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX", Locale.ROOT)

internal fun formatTransitObserverWindow(ingressMs: Long, egressMs: Long, displayZone: ZoneId): String {
    require(ingressMs < egressMs)
    fun format(ms: Long): String = observerClockFormat.format(Instant.ofEpochMilli(ms).atZone(displayZone))
    // Both dates and offsets matter when an interval crosses midnight or a daylight-saving transition.
    return "${format(ingressMs)} → ${format(egressMs)} [${displayZone.id}]"
}

internal data class TransitUtcJdWindow(val ingress: Double, val midpoint: Double, val egress: Double)

internal fun invertTransitWindow(
    midBjdTdb: Double,
    halfDurationDays: Double,
    invertEpoch: (Double) -> Double,
): TransitUtcJdWindow? {
    if (!midBjdTdb.isFinite() || !halfDurationDays.isFinite() || halfDurationDays <= 0 ||
        midBjdTdb - halfDurationDays >= midBjdTdb || midBjdTdb + halfDurationDays <= midBjdTdb
    ) return null
    val ingress = invertEpoch(midBjdTdb - halfDurationDays)
    val midpoint = invertEpoch(midBjdTdb)
    val egress = invertEpoch(midBjdTdb + halfDurationDays)
    return if (ingress.isFinite() && midpoint.isFinite() && egress.isFinite() &&
        ingress < midpoint && midpoint < egress
    ) TransitUtcJdWindow(ingress, midpoint, egress) else null
}
