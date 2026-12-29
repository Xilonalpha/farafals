package com.synthesis.data.local.entity

import com.synthesis.engine.physics.AstrophysicsConstants
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition

@Entity(
    tableName = "cached_exoplanets",
    primaryKeys = ["catalogSource", "toiId"]
)
data class CachedExoplanetEntity(
    val toiId: String,
    val ticId: String,
    val disposition: String,
    val catalogSource: String,
    val orbitalPeriodDays: Double?,
    val transitDurationHours: Double?,
    val transitDepthPpm: Double?,
    val planetRadiusEarth: Double?,
    val planetMassEarth: Double?,
    val insolationEarthFlux: Double?,
    val equilibriumTempK: Double?,
    val stellarTessMagnitude: Double?,
    val stellarDistancePc: Double?,
    val stellarEffTempK: Double?,
    val stellarRadiusSun: Double?,
    val createdDate: String?,
    val lastUpdated: String?,
    val worthInvestigatingScore: Float,
    val earthSimilarityIndex: Float?,
    val isInHabitableZone: Boolean,
    val isUnvettedCandidate: Boolean,
    val anomalyType: String?,
    val discoveryMethod: String?,
    val cachedAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): ExoplanetCandidate = ExoplanetCandidate(
        toiId = toiId,
        ticId = ticId,
        disposition = try { TfopwgDisposition.valueOf(disposition) } catch (e: Exception) { TfopwgDisposition.UNKNOWN },
        catalogSource = try { ExoplanetCatalogSource.valueOf(catalogSource) } catch (e: Exception) { ExoplanetCatalogSource.UNKNOWN },
        orbitalPeriodDays = orbitalPeriodDays?.takeIf { it.isFinite() && it > 0.0 },
        transitDurationHours = transitDurationHours?.takeIf { it.isFinite() && it > 0.0 },
        transitDepthPpm = transitDepthPpm?.takeIf { it.isFinite() && it > 0.0 && it <= 1_000_000.0 },
        planetRadiusEarth = planetRadiusEarth?.takeIf { it.isFinite() && it > 0.0 },
        // Historical schema does not retain mass provenance. Preserve raw value in DB only.
        planetMassEarth = null,
        insolationEarthFlux = insolationEarthFlux?.takeIf { it.isFinite() && it > 0.0 },
        equilibriumTempK = equilibriumTempK?.takeIf { it.isFinite() && it > 0.0 },
        stellarTessMagnitude = stellarTessMagnitude?.takeIf { it.isFinite() },
        photometricBand = "UNKNOWN",
        tmag = null,
        hostStarTmag = null,
        isLocalSnapshot = true,
        timestamp = cachedAt,
        stellarDistancePc = stellarDistancePc?.takeIf { it.isFinite() && it > 0.0 },
        stellarEffTempK = stellarEffTempK?.takeIf { it.isFinite() && it > 0.0 },
        stellarRadiusSun = stellarRadiusSun?.takeIf { it.isFinite() && it > 0.0 },
        createdDate = createdDate,
        lastUpdated = lastUpdated,
        worthInvestigatingScore = worthInvestigatingScore.takeIf { it.isFinite() && it in 0f..1f } ?: 0f,
        earthSimilarityIndex = AstrophysicsConstants.radiusEquilibriumSimilarity(planetRadiusEarth, equilibriumTempK),
        isInHabitableZone = AstrophysicsConstants.habitableZoneFluxStatus(insolationEarthFlux, stellarEffTempK) == "IN_HZ",
        hzStatus = AstrophysicsConstants.habitableZoneFluxStatus(insolationEarthFlux, stellarEffTempK),
        isUnvettedCandidate = isUnvettedCandidate,
        anomalyType = anomalyType,
        discoveryMethod = discoveryMethod
    )
}
