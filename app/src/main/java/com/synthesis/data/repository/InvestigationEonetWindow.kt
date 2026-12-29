package com.synthesis.data.repository

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal const val INVESTIGATION_EONET_DAYS = 30L

internal data class InvestigationEonetEvent(
    val id: String,
    val title: String,
    val category: String,
    val timestamp: Instant,
    val latitude: Double?,
    val longitude: Double?,
    val magnitude: Double?,
    val magnitudeUnit: String,
) {
    val sourceUrl: String get() = "https://eonet.gsfc.nasa.gov/api/v3/events/$id"
}

private fun JsonElement?.eonetString(): String? =
    this?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.takeIf { it.isNotBlank() }

private fun JsonElement?.eonetNumber(): Double? =
    this?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble?.takeIf { it.isFinite() }

/** EONET may include earlier geometry history even when an event matches the requested dates. */
internal fun parseInvestigationEonet(
    payload: JsonObject, from: LocalDate, through: LocalDate,
): List<InvestigationEonetEvent> {
    require(!from.isAfter(through))
    check(!payload.has("error") && !payload.has("errors"))
    val events = requireNotNull(payload.getAsJsonArray("events")) { "NASA EONET response has no event list" }
    val start = from.atStartOfDay().toInstant(ZoneOffset.UTC)
    val endExclusive = through.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
    val seen = HashSet<String>()
    return events.map { row ->
        val event = row.asJsonObject
        check(event.get("closed")?.isJsonNull == true) { "NASA EONET returned an unknown or closed event in an open-only request" }
        val id = requireNotNull(event.get("id").eonetString())
        check(id.matches(Regex("[A-Za-z0-9_-]+")) && seen.add(id)) { "NASA EONET event ID invalid or duplicated" }
        val title = requireNotNull(event.get("title").eonetString())
        val categories = event.getAsJsonArray("categories")?.mapNotNull { it.asJsonObject.get("title").eonetString() }
            .orEmpty().distinct().joinToString(", ").ifBlank { "Natural Event" }
        val withinWindow = requireNotNull(event.getAsJsonArray("geometry")).mapNotNull { raw ->
            val g = raw.asJsonObject
            val date = g.get("date").eonetString()?.let { runCatching { Instant.parse(it) }.getOrNull() }
            if (date != null && date >= start && date < endExclusive) date to g else null
        }
        val (date, sample) = checkNotNull(withinWindow.maxByOrNull { it.first }) {
            "NASA EONET event does not have a dated sample within the requested UTC window"
        }
        val coords = if (sample.get("type").eonetString() == "Point") sample.getAsJsonArray("coordinates") else null
        val longitude = coords?.takeIf { it.size() >= 2 }?.get(0).eonetNumber()?.takeIf { it in -180.0..180.0 }
        val latitude = coords?.takeIf { it.size() >= 2 }?.get(1).eonetNumber()?.takeIf { it in -90.0..90.0 }
        val magnitude = sample.get("magnitudeValue").eonetNumber()
        val unit = if (magnitude == null) "event_unquantified" else sample.get("magnitudeUnit").eonetString() ?: "unit_unspecified"
        InvestigationEonetEvent(id, title, categories, date,
            latitude.takeIf { longitude != null }, longitude.takeIf { latitude != null }, magnitude, unit)
    }.sortedWith(compareByDescending<InvestigationEonetEvent> { it.timestamp }.thenBy { it.id })
}
