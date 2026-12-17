package com.synthesis.domain.model.exoplanet

import com.synthesis.service.FitsHeader

/**
 * Metadata representing an astronomical space telescope observation target
 * retrieved from MAST (Mikulski Archive for Space Telescopes) or NASA Exoplanet Archive.
 */
data class MastObservationTarget(
    val id: String, // Unique catalog ID
    val targetName: String, // e.g. "TIC 384159646 (TOI-1895.01)"
    val ticId: String,
    val mission: String? = null, // e.g. "TESS", "Kepler", "K2", "JWST" — null until resolved from archive
    val sectorOrQuarter: String? = null, // e.g. "s0039-s0039" — null until resolved from archive
    val tceNumber: String? = null, // Null unless an explicit TCE identifier exists in the catalog
    val estimatedMag: Double? = null, // Null unless photometric magnitude was measured/retrieved
    val description: String = "",
    val scientificPriority: String? = null, // Null unless explicitly assigned by an analysis rubric
    val spectralType: String? = null, // Null unless retrieved from SIMBAD/ExoFOP/Gaia/TIC
    val raDeg: Double? = null,
    val decDeg: Double? = null,
    val isLiveSyncAvailable: Boolean = false // Must be verified via live archive query, never assumed true
)

/**
 * Real-time reactive state of the MAST data synchronization module.
 */
data class MastSyncState(
    val isSyncing: Boolean = false,
    val progressFraction: Float = 0.0f,
    val statusMessage: String = "Gata pentru sincronizare live cu arhivele MAST / NASA.",
    val lastSyncTimestampMs: Long = 0L,
    val activeTarget: MastObservationTarget? = null,
    val syncedPointsCount: Int = 0,
    val syncedMission: String? = null,
    val syncedSector: String? = null,
    val activeError: String? = null
)

/**
 * Complete synchronized dataset ready for immediate multi-engine astronomical analysis.
 */
data class MastSyncResult(
    val target: MastObservationTarget,
    val dataPoints: List<PhotometricDataPoint>,
    val periodicDetection: PeriodicTransitDetectionResult,
    val templateScores: List<TemplateMatchScore>,
    val bayesianMetrics: BayesianUncertaintyMetrics?,
    val executionTimeMs: Long,
    val logSummary: String
)
