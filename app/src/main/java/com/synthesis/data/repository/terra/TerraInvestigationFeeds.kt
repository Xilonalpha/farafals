package com.synthesis.data.repository.terra

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.domain.model.ObservationTimeRole
import com.synthesis.domain.model.ObservationType
import com.synthesis.domain.model.terra.TerraTimedScalar
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Shares the Terra Frontier contract; the investigation route must not reinterpret raw units or UTC. */
internal fun parseInvestigationMarine(root: JsonObject, lat: Double, lon: Double, retrieved: Instant): List<ObservationEntity> {
    val sample = parseTerraMarine(root, lat, lon, retrieved) ?: return emptyList()
    val height = sample.waveHeightM ?: return emptyList()
    val valid = Instant.parse(sample.modelTimestampUtc ?: return emptyList())
    return listOf(ObservationEntity(
        id = "marine_wave_${lat}_${lon}_${valid.toEpochMilli()}",
        investigationId = "",
        sourceId = "open_meteo_marine",
        sourceName = "Open-Meteo Marine (NWP Forecast)",
        entity = "Ocean Wave & SST (${String.format(Locale.US, "%.2f, %.2f", lat, lon)})",
        timestamp = valid.toEpochMilli(),
        latitude = sample.latitude,
        longitude = sample.longitude,
        altitude = null,
        value = height,
        unit = "m",
        expectedValue = null,
        deviation = null,
        rawData = "https://open-meteo.com/en/docs/marine-weather-api",
        normalizedData = "[NWP_MODEL_FORECAST] Wave=${String.format(Locale.US, "%.2f m", height)}" +
            " | period=${sample.wavePeriodS?.let { "$it s" } ?: "N/A"} | valid=$valid" +
            " | SST=${sample.sstCelsius?.let { String.format(Locale.US, "%.1f °C", it) } ?: "N/A"}" +
            " | Current=${sample.currentVelocityMs?.let { String.format(Locale.US, "%.3f m/s", it) } ?: "N/A"}",
        uncertainty = Float.NaN,
        observationType = ObservationType.GEOLOGICAL.name,
        timeRole = ObservationTimeRole.MODEL_VALIDITY.name,
        coordinateFrame = "WGS84",
        retrievedAtMs = retrieved.toEpochMilli(),
    ))
}

internal fun parseInvestigationNoaa(kp: JsonArray?, wind: JsonArray?, goes: JsonArray?, retrieved: Instant): List<ObservationEntity> {
    fun row(sample: TerraTimedScalar, kind: String, description: String, unit: String, path: String,
            role: ObservationTimeRole, age: Duration): ObservationEntity? {
        if (!recentEnough(sample.observedAtUtc, retrieved, age)) return null
        val time = Instant.parse(sample.observedAtUtc)
        return ObservationEntity(
            id = "swpc_${kind}_${time.toEpochMilli()}",
            investigationId = "",
            sourceId = "noaa_swpc",
            sourceName = "NOAA SWPC",
            entity = description,
            timestamp = time.toEpochMilli(),
            latitude = null,
            longitude = null,
            altitude = null,
            value = sample.value,
            unit = unit,
            expectedValue = null,
            deviation = null,
            rawData = "https://services.swpc.noaa.gov/$path",
            normalizedData = "$description: ${sample.value} $unit | source time=$time" +
                (sample.platform?.let { " | platform=$it" } ?: ""),
            uncertainty = Float.NaN,
            observationType = ObservationType.ASTRONOMICAL.name,
            timeRole = role.name,
            retrievedAtMs = retrieved.toEpochMilli(),
        )
    }
    return listOfNotNull(
        kp?.let { parseTerraKp(it, retrieved) }?.let {
            row(it,"kp","Planetary Kp Index","Kp","products/noaa-planetary-k-index.json",
                ObservationTimeRole.AGGREGATE_PERIOD,Duration.ofHours(8))
        },
        wind?.let { parseTerraWind(it, retrieved) }?.let {
            row(it,"wind","Solar Wind Speed","km/s","json/rtsw/rtsw_wind_1m.json",
                ObservationTimeRole.OBSERVED_EVENT,Duration.ofMinutes(30))
        },
        goes?.let { parsePrimaryGoesLongBand(it, retrieved) }?.let {
            row(it,"goes_xray","GOES Primary 0.1–0.8 nm","W/m^2","json/goes/primary/xrays-1-day.json",
                ObservationTimeRole.OBSERVED_EVENT,Duration.ofMinutes(30))
        },
    )
}
