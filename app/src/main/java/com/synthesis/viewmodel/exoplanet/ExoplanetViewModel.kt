package com.synthesis.viewmodel.exoplanet

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository
import com.synthesis.domain.model.ExoplanetCandidate
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ExoplanetFilter(
    val title: String,
    val displayName: String = title,
    val badgeColorHex: Long = 0xFF00E5FF
) {
    ALL("Toate Candidates"),
    PURE_TIC_NO_TOI("🪐 TIC Fără TOI", badgeColorHex = 0xFFFF1744),
    UNVETTED_NEW_WORLDS("Lumi Noi Nevalidate", badgeColorHex = 0xFFE040FB),
    HABITABLE_ZONE("Zona Habitabilă", badgeColorHex = 0xFF00E5FF),
    PHL_HABITABLE("Catalog PHL", badgeColorHex = 0xFF00E676),
    CHEOPS_GAIA("CHEOPS & Gaia", badgeColorHex = 0xFF00B0FF),
    KEPLER("Kepler / K2", badgeColorHex = 0xFFFF9100),
    CONFIRMED("Confirmate", badgeColorHex = 0xFF00E676)
}

data class ExoplanetSyncInfo(
    val lastSyncTimeMillis: Long = 0L,
    val formattedLastSync: String = "Nesincronizat",
    val syncSucceeded: Boolean? = null,
    val lastErrorMessage: String? = null
)

enum class ExoplanetSyncBadgeState(val label: String) {
    LOCAL("LOCAL"),
    SINCRONIZAT("SINCRONIZAT"),
    EXPIRAT("EXPIRAT"),
    EROARE_SYNC("EROARE SYNC")
}

internal fun resolveExoplanetSyncBadge(
    syncInfo: ExoplanetSyncInfo?,
    nowMillis: Long = System.currentTimeMillis(),
    staleThresholdMs: Long = 24L * 60L * 60L * 1000L
): Pair<ExoplanetSyncBadgeState, String> {
    if (syncInfo == null) return ExoplanetSyncBadgeState.LOCAL to "Nesincronizat"
    if (syncInfo.syncSucceeded == false) {
        val lastOk = syncInfo.lastSyncTimeMillis.takeIf { it > 0L }?.let { " • ultim ok: ${syncInfo.formattedLastSync}" }.orEmpty()
        val errSuffix = syncInfo.lastErrorMessage?.take(48)?.let { " ($it)" }.orEmpty()
        return ExoplanetSyncBadgeState.EROARE_SYNC to "Eroare sincronizare$errSuffix$lastOk"
    }
    val ts = syncInfo.lastSyncTimeMillis
    if (ts <= 0L || ts > nowMillis || syncInfo.syncSucceeded != true) return ExoplanetSyncBadgeState.LOCAL to "Nesincronizat"
    val ageMs = (nowMillis - ts).coerceAtLeast(0L)
    val ageLabel = when {
        ageMs < 60_000L -> "acum"
        ageMs < 3_600_000L -> "${ageMs / 60_000L}m"
        ageMs < 86_400_000L -> "${ageMs / 3_600_000L}h"
        else -> "${ageMs / 86_400_000L}z"
    }
    return if (ageMs >= staleThresholdMs) {
        ExoplanetSyncBadgeState.EXPIRAT to "${syncInfo.formattedLastSync} (vechime $ageLabel)"
    } else {
        ExoplanetSyncBadgeState.SINCRONIZAT to "${syncInfo.formattedLastSync} ($ageLabel)"
    }
}

sealed interface ExoplanetUiState {
    object Loading : ExoplanetUiState
    data class Success(
        val displayedCandidates: List<ExoplanetCandidate> = emptyList(),
        val allCount: Int = displayedCandidates.size,
        val unvettedCount: Int = displayedCandidates.count { it.isUnvettedCandidate }
    ) : ExoplanetUiState
    data class Error(val message: String) : ExoplanetUiState
}

@HiltViewModel
class ExoplanetViewModel @Inject constructor(
    private val repository: ExoplanetCatalogRepository
) : ViewModel() {

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ExoplanetFilter.ALL)
    val selectedFilter: StateFlow<ExoplanetFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _syncInfo = MutableStateFlow<ExoplanetSyncInfo?>(ExoplanetSyncInfo())
    val syncInfo: StateFlow<ExoplanetSyncInfo?> = _syncInfo.asStateFlow()

    private val _uiState = MutableStateFlow<ExoplanetUiState>(ExoplanetUiState.Loading)
    val uiState: StateFlow<ExoplanetUiState> = _uiState.asStateFlow()

    private var syncPrefs: android.content.SharedPreferences? = null

    init {
        loadCandidates()
    }

    private fun formatSyncTimestamp(millis: Long): String {
        if (millis <= 0L) return "Nesincronizat"
        val sdf = java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(millis))
    }

    fun loadSyncInfo(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("exoplanet_sync_prefs", Context.MODE_PRIVATE)
        syncPrefs = prefs
        val lastMs = prefs.getLong("last_sync_ms", 0L)
        val hasStatus = prefs.contains("last_sync_ok")
        val lastOk = if (hasStatus) prefs.getBoolean("last_sync_ok", true) else null
        val lastErr = prefs.getString("last_sync_error", null)
        _syncInfo.value = ExoplanetSyncInfo(
            lastSyncTimeMillis = lastMs,
            formattedLastSync = formatSyncTimestamp(lastMs),
            // Remote rows are in memory only; a historical success is not a current sync.
            syncSucceeded = if (lastOk == false) false else repository.refreshState.value.lastFetchedMs?.let { !repository.refreshState.value.isStale },
            lastErrorMessage = lastErr
        )
    }

    private var loadJob: kotlinx.coroutines.Job? = null

    fun loadCandidates() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = ExoplanetUiState.Loading
            try {
                combine(
                    repository.getCandidatesFlow(),
                    _selectedFilter,
                    _searchQuery
                ) { candidates, filter, query ->
                    Triple(candidates, applyFilterAndSearch(candidates, filter, query), candidates.count { it.isUnvettedCandidate })
                }.collect { (candidates, filtered, unvettedCount) ->
                    _uiState.value = ExoplanetUiState.Success(
                        displayedCandidates = filtered,
                        allCount = candidates.size,
                        unvettedCount = unvettedCount
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = ExoplanetUiState.Error(e.localizedMessage ?: "Eroare la încărcare")
            }
        }
    }

    fun refreshCandidates() {
        if (!_isRefreshing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val ok = repository.refreshAllData()
                if (ok) {
                    val nowMs = repository.refreshState.value.lastFetchedMs ?: error("Sincronizare fără timestamp verificabil")
                    syncPrefs?.edit()
                        ?.putLong("last_sync_ms", nowMs)
                        ?.putBoolean("last_sync_ok", true)
                        ?.remove("last_sync_error")
                        ?.apply()
                    _syncInfo.value = ExoplanetSyncInfo(
                        lastSyncTimeMillis = nowMs,
                        formattedLastSync = formatSyncTimestamp(nowMs),
                        syncSucceeded = true,
                        lastErrorMessage = null
                    )
                } else {
                    val err = repository.refreshState.value.lastError ?: "Endpoint indisponibil"
                    val prev = _syncInfo.value ?: ExoplanetSyncInfo()
                    syncPrefs?.edit()
                        ?.putBoolean("last_sync_ok", false)
                        ?.putString("last_sync_error", err)
                        ?.apply()
                    _syncInfo.value = prev.copy(syncSucceeded = false, lastErrorMessage = err)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val err = e.localizedMessage ?: "Eroare de rețea"
                val prev = _syncInfo.value ?: ExoplanetSyncInfo()
                syncPrefs?.edit()
                    ?.putBoolean("last_sync_ok", false)
                    ?.putString("last_sync_error", err)
                    ?.apply()
                _syncInfo.value = prev.copy(syncSucceeded = false, lastErrorMessage = err)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun triggerEphemerisSync() {
        refreshCandidates()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: ExoplanetFilter) {
        _selectedFilter.value = filter
    }

    private fun applyFilterAndSearch(
        list: List<ExoplanetCandidate>,
        filter: ExoplanetFilter,
        query: String
    ): List<ExoplanetCandidate> {
        return list.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.candidateName.contains(query, ignoreCase = true) ||
                item.ticId.contains(query, ignoreCase = true) ||
                item.toiId.contains(query, ignoreCase = true)

            val matchesFilter = when (filter) {
                ExoplanetFilter.ALL -> true
                ExoplanetFilter.PURE_TIC_NO_TOI -> item.catalogSource == com.synthesis.domain.model.ExoplanetCatalogSource.PURE_TIC_CATALOG
                ExoplanetFilter.UNVETTED_NEW_WORLDS -> item.isUnvettedCandidate
                ExoplanetFilter.HABITABLE_ZONE -> item.isInHabitableZone
                // SYN-353: Verify genuine PHL catalog membership rather than any HZ object with ESI > 0.7
                ExoplanetFilter.PHL_HABITABLE ->
                    item.catalogSource == com.synthesis.domain.model.ExoplanetCatalogSource.PHL_HABITABLE ||
                        item.disposition == com.synthesis.domain.model.TfopwgDisposition.PHL_HABITABLE
                ExoplanetFilter.CHEOPS_GAIA -> item.catalogSource.name.contains("CHEOPS") || item.catalogSource.name.contains("GAIA")
                ExoplanetFilter.KEPLER -> item.catalogSource.name.contains("KEPLER") || item.catalogSource.name.contains("K2")
                ExoplanetFilter.CONFIRMED -> item.disposition == com.synthesis.domain.model.TfopwgDisposition.CONFIRMED ||
                    item.disposition == com.synthesis.domain.model.TfopwgDisposition.CP ||
                    item.disposition == com.synthesis.domain.model.TfopwgDisposition.KP ||
                    item.disposition == com.synthesis.domain.model.TfopwgDisposition.CONFIRMED_BENCHMARK
            }

            matchesQuery && matchesFilter
        }
    }
}
