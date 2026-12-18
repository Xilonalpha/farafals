package com.synthesis.viewmodel

import androidx.core.content.edit

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.local.UserApiKeysState
import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.data.local.entity.InvestigationEntity
import com.synthesis.data.local.entity.toDomainModel
import com.synthesis.data.repository.SourceOrchestrator
import com.synthesis.data.repository.SynthesisRepository
import com.synthesis.domain.model.Discovery
import com.synthesis.domain.model.Investigation
import com.synthesis.domain.model.InvestigationStatus
import com.synthesis.service.worker.CelestialSyncInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: SynthesisRepository,
    private val sourceOrchestrator: SourceOrchestrator,
    private val userApiKeysStore: UserApiKeysStore
) : ViewModel() {

    val apiKeysState: StateFlow<UserApiKeysState> = userApiKeysStore.keysState

    fun saveApiKeys(
        groq: String,
        mistral: String,
        nasa: String,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val committed = withContext(Dispatchers.IO) {
                userApiKeysStore.saveKeys(groq, mistral, nasa)
            }
            onComplete?.invoke(committed)
        }
    }

    fun clearApiKeys(onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val committed = withContext(Dispatchers.IO) {
                userApiKeysStore.clearAllKeys()
            }
            onComplete?.invoke(committed)
        }
    }

    val investigations: StateFlow<List<Investigation>> = flow {
        repository.getAllInvestigations().collect { entities ->
            emit(entities.map { it.toDomainModel() })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val discoveries: StateFlow<List<Discovery>> = flow {
        repository.getAllDiscoveries().collect { entities ->
            emit(entities.map { it.toDomainModel() })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTasks: StateFlow<List<Investigation>> = investigations.map { list ->
        list.filter { it.status in setOf(InvestigationStatus.PENDING, InvestigationStatus.ACTIVE, InvestigationStatus.ANALYZING, InvestigationStatus.CORRELATING) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _syncInfo = MutableStateFlow(
        CelestialSyncInfo(
            lastSyncMillis = 0L,
            formattedLastSync = "Nesincronizat",
            gmstHours = computeCurrentGmstHours(),
            isOnline = false,
            onlineSourcesCount = sourceOrchestrator.getOnlineSources().size,
            totalSourcesCount = sourceOrchestrator.sources.value.size
        )
    )
    val syncInfo: StateFlow<CelestialSyncInfo> = _syncInfo.asStateFlow()

    fun loadSyncInfo(context: Context) {
        val prefs = context.getSharedPreferences("synthesis_sync_prefs", Context.MODE_PRIVATE)
        val lastCheckMs = prefs.getLong("last_health_check_ms", prefs.getLong("last_sync_ms", 0L))
        val lastDataSyncMs = prefs.getLong("last_data_sync_ms", 0L)
        val cachedOnline = prefs.getBoolean("last_sync_online", false)
        val onlineCount = prefs.getInt("last_sync_online_count", sourceOrchestrator.getOnlineSources().size)
        val totalCount = sourceOrchestrator.sources.value.size
        // SYN-323: Expire cached connectivity snapshots so stale SharedPreferences never present as live online
        val now = System.currentTimeMillis()
        val isStale = lastCheckMs > 0L && (now - lastCheckMs) > SNAPSHOT_TTL_MS
        val effectiveOnline = cachedOnline && !isStale && lastCheckMs > 0L
        val formattedLabel = when {
            lastCheckMs <= 0L -> "Neverificat"
            isStale -> "Snapshot expirat (${formatUtcTimestamp(lastCheckMs)})"
            else -> "Verificat ${formatUtcTimestamp(lastCheckMs)}"
        }
        _syncInfo.value = CelestialSyncInfo(
            lastSyncMillis = lastCheckMs,
            formattedLastSync = formattedLabel,
            gmstHours = computeCurrentGmstHours(now),
            isOnline = effectiveOnline,
            onlineSourcesCount = if (isStale) 0 else onlineCount,
            totalSourcesCount = totalCount,
            lastHealthCheckMillis = lastCheckMs,
            lastDataSyncMillis = lastDataSyncMs,
            isSnapshotStale = isStale
        )
    }

    fun createInvestigation(
        title: String,
        query: String,
        onResult: ((Result<String>) -> Unit)? = null
    ): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                repository.createInvestigation(
                    InvestigationEntity(
                        id = id,
                        title = title.trim().ifBlank { "Investigație Științifică" },
                        query = query.trim(),
                        status = InvestigationStatus.ACTIVE.name,
                        createdAt = now,
                        updatedAt = now,
                        sourcesConsulted = 0,
                        anomaliesFound = 0,
                        confidenceScore = 0.0f
                    )
                )
                onResult?.invoke(Result.success(id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult?.invoke(Result.failure(e))
            }
        }
        return id
    }

    fun triggerLiveSync(context: Context) {
        viewModelScope.launch {
            sourceOrchestrator.runHealthChecks()
            val onlineCount = sourceOrchestrator.getOnlineSources().size
            val totalCount = sourceOrchestrator.sources.value.size
            val now = System.currentTimeMillis()
            val isOnline = onlineCount > 0
            val prefs = context.getSharedPreferences("synthesis_sync_prefs", Context.MODE_PRIVATE)
            val existingDataSyncMs = prefs.getLong("last_data_sync_ms", 0L)
            // SYN-322: Record health-check timestamp separately from data-import sync timestamp
            prefs.edit {
                putLong("last_health_check_ms", now)
                putLong("last_sync_ms", now)
                putBoolean("last_sync_online", isOnline)
                putInt("last_sync_online_count", onlineCount)
            }

            _syncInfo.value = CelestialSyncInfo(
                lastSyncMillis = now,
                formattedLastSync = "Health ${formatUtcTimestamp(now)} ($onlineCount/$totalCount)",
                gmstHours = computeCurrentGmstHours(now),
                isOnline = isOnline,
                onlineSourcesCount = onlineCount,
                totalSourcesCount = totalCount,
                lastHealthCheckMillis = now,
                lastDataSyncMillis = existingDataSyncMs,
                isSnapshotStale = false
            )
        }
    }

    private fun formatUtcTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    companion object {
        const val SNAPSHOT_TTL_MS: Long = 15L * 60L * 1000L

        /**
         * SYN-324: IAU 1982 Greenwich Mean Sidereal Time (GMST) in hours [0, 24).
         * Uses UT1 = UTC + dut1Seconds. When dut1Seconds = 0.0 (default, no live IERS Bulletin A),
         * UTC approximates UT1 within |ΔUT1| ≤ 0.9 s (~15 arcsec in hour angle).
         */
        fun computeCurrentGmstHours(
            nowMillis: Long = System.currentTimeMillis(),
            dut1Seconds: Double = 0.0
        ): Double {
            if (!dut1Seconds.isFinite()) return Double.NaN
            val jdUt1 = ((nowMillis + dut1Seconds * 1000.0) / 86400000.0) + 2440587.5
            val d = jdUt1 - 2451545.0
            val t = d / 36525.0
            val gmstDeg = 280.46061837 +
                360.98564736629 * d +
                0.000387933 * t * t -
                (t * t * t) / 38710000.0
            val normDeg = ((gmstDeg % 360.0) + 360.0) % 360.0
            return normDeg / 15.0
        }
    }
}
