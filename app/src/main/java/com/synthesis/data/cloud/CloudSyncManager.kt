package com.synthesis.data.cloud

import com.google.gson.Gson
import com.synthesis.data.local.SynthesisDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.synthesis.domain.model.exoplanet.LiveObservationSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val database: SynthesisDatabase,
    private val gson: Gson
) {
    private val _telemetry = MutableStateFlow(SyncTelemetry())
    val telemetry: StateFlow<SyncTelemetry> = _telemetry.asStateFlow()

    private fun pending(count: Long) = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    // Preserve the historical JSON-string fields, but escape one row at a time.
    // The pinned read ensures that paging cannot reorder or skip concurrent writes.
    private suspend fun encode(out: java.io.Writer, session: LiveObservationSession?): SyncTelemetry {
        val timestamp = System.currentTimeMillis()
        val header = CloudBackupBundle(timestamp, investigationsJson = "", discoveriesJson = "")
        out.write("{\"exportTimestamp\":$timestamp,\"appVersion\":${gson.toJson(header.appVersion)}")
        out.write(",\"snapshotScope\":${gson.toJson(header.snapshotScope)}")
        suspend fun array(field: String, load: suspend (Int,Long) -> List<Any>): Long {
            out.write(",\"${field}\":\"[")
            var count = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val page = load(128,count)
                if (page.isEmpty()) break
                for (row in page) {
                    currentCoroutineContext().ensureActive()
                    if (count != 0L) out.write(",")
                    val escaped = gson.toJson(gson.toJson(row))
                    out.write(escaped,1,escaped.length-2)
                    count++
                }
            }
            out.write("]\"")
            return count
        }
        val (investigations,discoveries) = database.withTransaction {
            val a = array("investigationsJson",database.investigationDao()::exportPage)
            val b = array("discoveriesJson",database.xilonDiscoveryDao()::exportPage)
            check(a == database.investigationDao().exportCount() && b == database.xilonDiscoveryDao().exportCount())
            a to b
        }
        if (session != null) {
            out.write(",\"photometricSession\":")
            gson.toJson(session,out)
        }
        out.write("}")
        currentCoroutineContext().ensureActive()
        return _telemetry.value.copy(status = CloudSyncStatus.LOCAL_EXPORT_GENERATED,
            lastLocalExportTimestamp = timestamp, pendingRecordsCount = pending(investigations+discoveries),
            statusMessage = "Export local parțial generat ($investigations investigații, $discoveries descoperiri XILON).")
    }

    suspend fun createExportBackup(currentSession: LiveObservationSession?): String = withContext(Dispatchers.IO) {
        val writer = java.io.StringWriter()
        _telemetry.value = encode(writer,currentSession)
        writer.toString()
    }

    suspend fun writeExportBackupToFile(
        outputFile: java.io.File,
        currentSession: LiveObservationSession?
    ): Result<java.io.File> = withContext(Dispatchers.IO) {
        try {
            val target = outputFile.absoluteFile.toPath()
            val parent = requireNotNull(target.parent)
            Files.createDirectories(parent)
            val tmp = Files.createTempFile(parent,".snapshot-",".tmp")
            try {
                val stats = tmp.toFile().outputStream().use { stream ->
                    stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        val receipt = encode(writer,currentSession)
                        writer.flush()
                        stream.fd.sync()
                        receipt
                    }
                }
                currentCoroutineContext().ensureActive()
                Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
                _telemetry.value = stats.copy(status = CloudSyncStatus.LOCAL_EXPORT_WRITTEN,
                    statusMessage = "Export JSON local scris în ${outputFile.name} (${stats.pendingRecordsCount} înregistrări).")
                Result.success(outputFile)
            } finally { Files.deleteIfExists(tmp) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            _telemetry.value = _telemetry.value.copy(status = CloudSyncStatus.ERROR,
                statusMessage = "Eroare la scrierea exportului JSON local.")
            Result.failure(failure)
        }
    }

    suspend fun triggerCloudSync(): Boolean = withContext(Dispatchers.IO) {
        val count = database.withTransaction {
            database.investigationDao().exportCount() + database.xilonDiscoveryDao().exportCount()
        }
        _telemetry.value = _telemetry.value.copy(
            status = CloudSyncStatus.OFFLINE_QUEUED,
            pendingRecordsCount = pending(count),
            statusMessage = "Fără backend cloud la distanță configurat: $count înregistrări salvate local în Room DB (folosește exportul JSON)."
        )
        false
    }
}
