package com.synthesis.data.cloud

import com.google.gson.Gson
import com.synthesis.data.local.dao.InvestigationDao
import com.synthesis.data.local.dao.XilonDiscoveryDao
import com.synthesis.domain.model.exoplanet.LiveObservationSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class CloudSyncStatus {
    IDLE,
    SYNCING,
    LOCAL_EXPORT_WRITTEN,
    LOCAL_EXPORT_GENERATED,
    OFFLINE_QUEUED,
    ERROR
}

data class SyncTelemetry(
    val status: CloudSyncStatus = CloudSyncStatus.IDLE,
    val lastSyncTimestamp: Long = 0L,
    val pendingRecordsCount: Int = 0,
    val lastLocalExportTimestamp: Long = 0L,
    val localBackupFormat: String = "Partial Local JSON Snapshot (Room DB: investigations + XILON discoveries + active session)",
    val statusMessage: String = "Sistemul de export local este pregătit (fără backend cloud configurat)."
)

data class CloudBackupBundle(
    val exportTimestamp: Long,
    val appVersion: String = com.synthesis.BuildConfig.VERSION_NAME,
    val snapshotScope: String = "PARTIAL_LOCAL_SNAPSHOT: investigations, xilon_discoveries, active_photometric_session_only",
    val investigationsJson: String,
    val discoveriesJson: String,
    val photometricSession: LiveObservationSession? = null
)

/**
 * Local Backup & JSON Snapshot Manager.
 * Exports a partial local snapshot (Room investigations, XILON discoveries, and current photometric session)
 * to portable JSON bundles without fabricating remote cloud sync status.
 */
@Singleton
class CloudSyncManager @Inject constructor(
    private val investigationDao: InvestigationDao,
    private val discoveryDao: XilonDiscoveryDao,
    private val gson: Gson
) {
    private val _telemetry = MutableStateFlow(SyncTelemetry())
    val telemetry: StateFlow<SyncTelemetry> = _telemetry.asStateFlow()

    suspend fun createExportBackup(currentSession: LiveObservationSession?): String = withContext(Dispatchers.IO) {
        val investigations = investigationDao.getAll().first()
        val discoveries = discoveryDao.getAllDiscoveries().first()

        val bundle = CloudBackupBundle(
            exportTimestamp = System.currentTimeMillis(),
            investigationsJson = gson.toJson(investigations),
            discoveriesJson = gson.toJson(discoveries),
            photometricSession = currentSession
        )
        val payload = gson.toJson(bundle)

        _telemetry.value = _telemetry.value.copy(
            status = CloudSyncStatus.LOCAL_EXPORT_GENERATED,
            lastLocalExportTimestamp = bundle.exportTimestamp,
            pendingRecordsCount = investigations.size + discoveries.size,
            statusMessage = "Snapshot JSON local parțial generat (${investigations.size} investigații, ${discoveries.size} descoperiri XILON; nesincronizat în cloud)."
        )

        payload
    }

    suspend fun writeExportBackupToFile(
        outputFile: java.io.File,
        currentSession: LiveObservationSession?
    ): Result<java.io.File> = withContext(Dispatchers.IO) {
        runCatching {
            val investigations = investigationDao.getAll().first()
            val discoveries = discoveryDao.getAllDiscoveries().first()
            val bundle = CloudBackupBundle(
                exportTimestamp = System.currentTimeMillis(),
                investigationsJson = gson.toJson(investigations),
                discoveriesJson = gson.toJson(discoveries),
                photometricSession = currentSession
            )
            val payload = gson.toJson(bundle)
            outputFile.parentFile?.mkdirs()
            outputFile.writeText(payload)
            _telemetry.value = _telemetry.value.copy(
                status = CloudSyncStatus.LOCAL_EXPORT_WRITTEN,
                lastLocalExportTimestamp = bundle.exportTimestamp,
                pendingRecordsCount = investigations.size + discoveries.size,
                statusMessage = "Export JSON local scris în ${outputFile.name} (${investigations.size} investigații, ${discoveries.size} descoperiri XILON)."
            )
            outputFile
        }.onFailure { err ->
            _telemetry.value = _telemetry.value.copy(
                status = CloudSyncStatus.ERROR,
                statusMessage = "Eroare la scrierea exportului JSON local: ${err.localizedMessage}"
            )
        }
    }

    suspend fun triggerCloudSync(): Boolean = withContext(Dispatchers.IO) {
        val investigations = investigationDao.getAll().first()
        val discoveries = discoveryDao.getAllDiscoveries().first()
        val count = investigations.size + discoveries.size
        _telemetry.value = _telemetry.value.copy(
            status = CloudSyncStatus.OFFLINE_QUEUED,
            pendingRecordsCount = count,
            statusMessage = "Fără backend cloud la distanță configurat: $count înregistrări salvate local în Room DB (folosește exportul JSON)."
        )
        false
    }
}
