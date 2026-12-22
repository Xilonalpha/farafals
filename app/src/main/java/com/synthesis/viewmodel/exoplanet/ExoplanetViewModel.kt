package com.synthesis.viewmodel.exoplanet

import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.synthesis.ui.screens.MixedDashboardDiskChart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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
    val rawTableCounts: Map<String, Int> = emptyMap(),
    val localCacheUnverified: Boolean = false,
    val legacyCacheRetained: Boolean = false,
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
        (if (syncInfo.cachedCount > 0 || ts in 1..nowMillis) "Copie locală • ${syncInfo.formattedLastSync}" else "Nesincronizat")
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
        val allCount: Long = displayedCandidates.size.toLong(),
        val unvettedCount: Long = displayedCandidates.count { archivePopulationFlags(it).unvetted }.toLong(),
        val matchingCount: Long = displayedCandidates.size.toLong(),
        val offset: Long = 0L,
        val nextOffset: Long? = null
    ) : ExoplanetUiState
    data class Error(val message: String) : ExoplanetUiState
}

@HiltViewModel
class ExoplanetViewModel @Inject constructor(
    private val repository: ExoplanetCatalogRepository,
    @ApplicationContext context: Context,
) : ViewModel() {

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ExoplanetFilter.ALL)
    val selectedFilter: StateFlow<ExoplanetFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _syncInfo = MutableStateFlow<ExoplanetSyncInfo?>(ExoplanetSyncInfo())
    val syncInfo: StateFlow<ExoplanetSyncInfo?> = _syncInfo.asStateFlow()
    internal val refreshProgress = repository.refreshState.map { it.progress }.distinctUntilChanged()
    internal val refreshFailureProgress = repository.refreshState.map { it.lastFailureProgress }.distinctUntilChanged()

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
    private val combinedOffset = MutableStateFlow(0L)
    private val combinedIndexRoot = context.filesDir.resolve("mixed-archive-all-rows")
    private val combinedScratch = context.cacheDir

    fun setCombinedArchiveOffset(offset: Long) {
        require(offset >= 0L)
        combinedOffset.value = offset
    }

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
            // Streaming row progress must not trigger repeated disk verification.
            repository.refreshState.map { it.copy(progress = null) }.distinctUntilChanged().collect { state ->
                val published = state.lastFetchedMs?.takeIf { it > 0L && (state.liveCount > 0 || state.cachedCount > 0) }
                val headerHint = if (published == null) repository.latestArchiveDiskGeneration() else null
                val reopened = if (published == null && headerHint != null) {
                    repository.latestVerifiedArchiveDiskMetadata()
                } else null
                val selection = selectArchiveGeneration(published, headerHint, reopened?.retrievedMillis)
                val generation = selection.generation
                if (_archiveGeneration.value != generation && _browseOffset.value != null) {
                    _browseOffset.value = 0L
                }
                _archiveGeneration.value = generation
                _archiveGenerationChecked.value = true
                val time = generation ?: 0L
                _syncInfo.value = ExoplanetSyncInfo(
                    lastSyncTimeMillis = time,
                    formattedLastSync = formatSyncTimestamp(time),
                    syncSucceeded = if (state.lastError != null) false else true.takeIf { state.liveCount > 0 && !state.isStale },
                    lastErrorMessage = state.lastError,
                    liveCount = state.liveCount,
                    cachedCount = maxOf(state.cachedCount, reopened?.rows ?: 0),
                    rawTableCounts = state.rawTableCounts.ifEmpty { reopened?.rawTableCounts.orEmpty() },
                    localCacheUnverified = selection.localCacheUnverified,
                    legacyCacheRetained = generation == null && repository.hasLegacyArchiveOnDisk(),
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
            combine(_archiveGenerationChecked, _archiveGeneration, repository.mixedSourcesChanged) { ready, generation, _ ->
                ready to generation
            }.collectLatest { (ready, generation) ->
                if (!ready) return@collectLatest
                _uiState.value = ExoplanetUiState.Loading
                combinedOffset.value = 0L
                var opened: MixedDashboardDiskChart? = null
                try {
                    val index = readMixedDashboard(combinedScratch, generation, reuse = { scope, checkActive ->
                        MixedDashboardDiskChart.reopenArchive(combinedIndexRoot, scope, checkActive)?.also { opened = it }
                    }) { scope, rows, checkActive ->
                        MixedDashboardDiskChart.publishArchive(combinedIndexRoot, scope, rows, checkActive).also { opened = it }
                    }
                    combine(_selectedFilter, _searchQuery, combinedOffset) { filter, query, offset ->
                        Triple(filter, query, offset)
                    }.collectLatest render@{ (filter, query, offset) ->
                        val matches = if (filter == ExoplanetFilter.ALL && query.isBlank()) null
                            else archiveFilterAndSearch(filter, query)
                        val page = withContext(Dispatchers.IO) {
                            val ctx = currentCoroutineContext()
                            index.filterPage(offset, ARCHIVE_BROWSE_PAGE_SIZE, matches, ctx::ensureActive)
                        }
                        if (offset > 0L && offset >= page.matching) {
                            combinedOffset.value = 0L
                            return@render
                        }
                        _uiState.value = ExoplanetUiState.Success(
                            displayedCandidates = page.rows, allCount = index.rows, unvettedCount = index.unvetted,
                            matchingCount = page.matching, offset = page.offset, nextOffset = page.nextOffset,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.value = ExoplanetUiState.Error(e.localizedMessage ?: "Eroare la încărcare")
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { opened?.close() }
                }
            }
        }
    }

    private var initialOnlineFetchRequested = false

    /** First connected visit fetches the complete catalog. Offline starts keep the local copy. */
    fun refreshInitialCatalogIfMissing() {
        if (initialOnlineFetchRequested || _archiveGeneration.value != null || repository.refreshState.value.lastFetchedMs != null) return
        initialOnlineFetchRequested = true
        refreshCandidates()
    }

    fun refreshCandidates() {
        if (!_isRefreshing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                repository.refreshAllData(diskPresentation = true)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun triggerEphemerisSync() {
        refreshCandidates()
    }

    fun setSearchQuery(query: String) {
        if (_searchQuery.value != query) {
            combinedOffset.value = 0L
            if (_browseOffset.value != null) _browseOffset.value = 0L
        }
        _searchQuery.value = query
    }

    fun setFilter(filter: ExoplanetFilter) {
        if (_selectedFilter.value != filter) {
            combinedOffset.value = 0L
            if (_browseOffset.value != null) _browseOffset.value = 0L
        }
        _selectedFilter.value = filter
    }


}

internal data class ArchiveGenerationSelection(val generation: Long?, val localCacheUnverified: Boolean)

/** An unverified header must neither replace a valid older generation nor supply a last-success time. */
internal fun selectArchiveGeneration(published: Long?, headerHint: Long?, reopened: Long?): ArchiveGenerationSelection =
    ArchiveGenerationSelection(
        generation = published ?: reopened,
        localCacheUnverified = published == null && reopened == null && headerHint != null,
    )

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
