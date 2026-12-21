package com.synthesis.viewmodel.exoplanet

import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.archivePopulationFlags
import com.synthesis.domain.model.matchingArchiveSearch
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
    PURE_TIC_NO_TOI("🪐 TIC with no verified TOI", badgeColorHex = 0xFFFF1744),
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
    val lastErrorMessage: String? = null,
    val liveCount: Int = 0,
    val cachedCount: Int = 0,
    val rawTableCounts: Map<String, Int> = emptyMap()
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
    if (ts <= 0L || ts > nowMillis || syncInfo.syncSucceeded != true) return ExoplanetSyncBadgeState.LOCAL to
        (if (syncInfo.cachedCount > 0) "Copie locală • ${syncInfo.formattedLastSync}" else "Nesincronizat")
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
        val unvettedCount: Int = displayedCandidates.count { archivePopulationFlags(it).unvetted },
        val catalogCandidates: List<ExoplanetCandidate> = displayedCandidates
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

    private val _archiveGeneration = MutableStateFlow<Long?>(null)
    val archiveGeneration = _archiveGeneration.asStateFlow()
    private val _archiveGenerationChecked = MutableStateFlow(false)
    val archiveGenerationChecked = _archiveGenerationChecked.asStateFlow()

    internal suspend fun summarizeNasaDashboard(generation: Long): NasaArchiveDiskSnapshot.BrowsePage? =
        repository.browseUnfilteredArchiveDisk(generation, 0L, 1)

    internal val mixedSourcesChanged get() = repository.mixedSourcesChanged
    internal suspend fun <T> readMixedDashboard(
        directory: java.io.File, generation: Long?, reuse: (String, () -> Unit) -> T?,
        read: (String, Iterable<ExoplanetCandidate>, () -> Unit) -> T,
    ): T = repository.readMixedDashboard(directory, generation, reuse, read)

    fun stopCombinedCatalog() {
        loadJob?.cancel()
        loadJob = null
        _uiState.value = ExoplanetUiState.Loading
    }
    private val _browseOffset = MutableStateFlow<Long?>(null)
    val browseOffset = _browseOffset.asStateFlow()
    private val _browsePage = MutableStateFlow<NasaArchiveDiskSnapshot.BrowsePage?>(null)
    internal val browsePage = _browsePage.asStateFlow()
    private val _browseLoading = MutableStateFlow(false)
    val browseLoading = _browseLoading.asStateFlow()

    private var loadJob: kotlinx.coroutines.Job? = null

    fun setArchiveBrowseOffset(offset: Long?) {
        val wasDiskOnly = _browseOffset.value != null
        _browseOffset.value = offset
        if (!wasDiskOnly && offset != null) {
            loadJob?.cancel()
            loadJob = null
            _uiState.value = ExoplanetUiState.Loading
        } else if (wasDiskOnly && offset == null) {
            loadCandidates()
        }
    }

    init {
        viewModelScope.launch {
            repository.refreshState.collect { state ->
                val generation = repository.latestArchiveDiskGeneration()
                if (_archiveGeneration.value != generation && _browseOffset.value != null) {
                    _browseOffset.value = 0L
                }
                _archiveGeneration.value = generation
                _archiveGenerationChecked.value = true
                val time = state.lastFetchedMs ?: 0L
                _syncInfo.value = ExoplanetSyncInfo(
                    lastSyncTimeMillis = time,
                    formattedLastSync = formatSyncTimestamp(time),
                    syncSucceeded = if (state.lastError != null) false else true.takeIf { state.liveCount > 0 && !state.isStale },
                    lastErrorMessage = state.lastError,
                    liveCount = state.liveCount,
                    cachedCount = state.cachedCount,
                    rawTableCounts = state.rawTableCounts
                )
            }
        }
        viewModelScope.launch {
            combine(_archiveGeneration, _browseOffset, _selectedFilter, _searchQuery) { generation, offset, filter, query ->
                Triple(generation, offset,
                    if (filter == ExoplanetFilter.ALL && query.isBlank()) null else archiveFilterAndSearch(filter, query))
            }.collectLatest { (generation, offset, matches) ->
                _browsePage.value = null
                _browseLoading.value = generation != null && offset != null
                try {
                    if (generation != null && offset != null) {
                        val page = if (matches == null)
                            repository.browseUnfilteredArchiveDisk(generation,offset,ARCHIVE_BROWSE_PAGE_SIZE)
                        else repository.browseArchiveDisk(generation,offset,ARCHIVE_BROWSE_PAGE_SIZE,matches)
                        if (page == null && offset != 0L) _browseOffset.value = 0L
                        _browsePage.value = page
                    }
                } finally {
                    _browseLoading.value = false
                }
            }
        }
    }

    private fun formatSyncTimestamp(millis: Long): String {
        if (millis <= 0L) return "Nesincronizat"
        val sdf = java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(millis))
    }

    fun loadCandidates() {
        if (_browseOffset.value != null) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = ExoplanetUiState.Loading
            try {
                combine(
                    repository.getCandidatesFlow(),
                    _selectedFilter,
                    _searchQuery
                ) { candidates, filter, query ->
                    Triple(candidates, applyFilterAndSearch(candidates, filter, query), candidates.count { archivePopulationFlags(it).unvetted })
                }.flowOn(kotlinx.coroutines.Dispatchers.Default).collect { (candidates, filtered, unvettedCount) ->
                    _uiState.value = ExoplanetUiState.Success(
                        displayedCandidates = filtered,
                        allCount = candidates.size,
                        unvettedCount = unvettedCount,
                        catalogCandidates = candidates
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = ExoplanetUiState.Error(e.localizedMessage ?: "Eroare la încărcare")
            }
        }
    }

    private var initialOnlineFetchRequested = false

    /** First connected visit fetches the complete catalog. Offline starts keep the local copy. */
    fun refreshInitialCatalogIfMissing() {
        if (initialOnlineFetchRequested || repository.refreshState.value.lastFetchedMs != null) return
        initialOnlineFetchRequested = true
        refreshCandidates()
    }

    fun refreshCandidates() {
        if (!_isRefreshing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                repository.refreshAllData()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun triggerEphemerisSync() {
        refreshCandidates()
    }

    fun setSearchQuery(query: String) {
        if (_browseOffset.value != null && _searchQuery.value != query) _browseOffset.value = 0L
        _searchQuery.value = query
    }

    fun setFilter(filter: ExoplanetFilter) {
        if (_browseOffset.value != null && _selectedFilter.value != filter) _browseOffset.value = 0L
        _selectedFilter.value = filter
    }

    private fun applyFilterAndSearch(
        list: List<ExoplanetCandidate>,
        filter: ExoplanetFilter,
        query: String
    ): List<ExoplanetCandidate> = list.filter(archiveFilterAndSearch(filter, query))
}

internal const val ARCHIVE_BROWSE_PAGE_SIZE = 30

internal fun archiveFilterAndSearch(filter: ExoplanetFilter, query: String): (ExoplanetCandidate) -> Boolean {
    val matchesSearch = matchingArchiveSearch(query)
    return { item ->
        val matchesQuery = matchesSearch(item)

        val matchesFilter = when (filter) {
            ExoplanetFilter.ALL -> true
            ExoplanetFilter.PURE_TIC_NO_TOI ->
                item.catalogSource == com.synthesis.domain.model.ExoplanetCatalogSource.PURE_TIC_CATALOG &&
                    item.officialToiId == null
            ExoplanetFilter.UNVETTED_NEW_WORLDS -> archivePopulationFlags(item).unvetted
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
