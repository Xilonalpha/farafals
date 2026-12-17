package com.synthesis.service.worker

data class CelestialSyncInfo(
    val lastSyncMillis: Long = 0L,
    val formattedLastSync: String = "Nesincronizat",
    val gmstHours: Double = Double.NaN,
    val isOnline: Boolean = false,
    val onlineSourcesCount: Int = 0,
    val totalSourcesCount: Int = 0,
    val lastHealthCheckMillis: Long = lastSyncMillis,
    val lastDataSyncMillis: Long = 0L,
    val isSnapshotStale: Boolean = false,
    val gmstApproximationNote: String = "IAU 1982 GMST (aproximație UTC≈UT1, |ΔUT1|≤0.9s ≈ 15\")"
)
