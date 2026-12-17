package com.synthesis.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.repository.SynthesizedResearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class SynthesizedResearchViewModel @Inject constructor(
    private val repository: SynthesizedResearchRepository
) : ViewModel() {

    val searchQuery = MutableStateFlow("")
    val selectedCategory = MutableStateFlow<String?>(null)
    val bookmarkedOnly = MutableStateFlow(false)

    val allResearch: StateFlow<List<SynthesizedResearchEntity>> = repository.allResearch
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredResearch: StateFlow<List<SynthesizedResearchEntity>> = combine(
        allResearch,
        searchQuery,
        selectedCategory,
        bookmarkedOnly
    ) { list, query, category, onlyBookmarked ->
        list.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.targetName.contains(query, ignoreCase = true) ||
                item.summary.contains(query, ignoreCase = true)
            val matchesCategory = category == null || item.researchCategory.equals(category, ignoreCase = true)
            val matchesBookmark = !onlyBookmarked || item.isBookmarked
            matchesQuery && matchesCategory && matchesBookmark
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _legacyCleanupError = MutableStateFlow<String?>(null)
    val legacyCleanupError: StateFlow<String?> = _legacyCleanupError.asStateFlow()

    init {
        seedInitialResearch()
    }

    /**
     * Purges any legacy fabricated seed entries (unlaunched Roman/PLATO, false LHS 475 b CO2,
     * false TOI-715 exomoon). Does not insert synthetic or unverified research records.
     * SYN-468: Reports DAO failures explicitly instead of silently swallowing exceptions.
     */
    fun seedInitialResearch() {
        viewModelScope.launch {
            purgeLegacyFabricatedEntries()
        }
    }

    internal suspend fun purgeLegacyFabricatedEntries(): Result<Unit> {
        val legacyFabricatedIds = listOf(
            "synth_jwst_lhs475b",
            "synth_roman_rl2026",
            "synth_plato_hd189",
            "synth_tess_ocean_koi"
        )
        val failedIds = mutableListOf<String>()
        var lastError: Throwable? = null
        legacyFabricatedIds.forEach { id ->
            runCatching {
                repository.deleteResearchById(id)
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                failedIds.add(id)
                lastError = err
            }
        }
        return if (failedIds.isEmpty()) {
            _legacyCleanupError.value = null
            Result.success(Unit)
        } else {
            val msg = "Eroare curățare intrări legacy (${failedIds.joinToString(", ")}): ${lastError?.message ?: "eroare Room DB"}"
            _legacyCleanupError.value = msg
            _persistenceEvents.tryEmit(ResearchPersistenceEvent.Error(msg))
            Result.failure(lastError ?: IllegalStateException(msg))
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        searchQuery.value = newQuery
    }

    fun onCategorySelected(category: String?) {
        selectedCategory.value = if (selectedCategory.value == category) null else category
    }

    fun onToggleBookmarkFilter() {
        bookmarkedOnly.value = !bookmarkedOnly.value
    }

    fun toggleBookmark(item: SynthesizedResearchEntity) {
        viewModelScope.launch {
            repository.toggleBookmark(item.id, item.isBookmarked)
        }
    }

    sealed class ResearchPersistenceEvent {
        data class Saved(val id: String, val title: String) : ResearchPersistenceEvent()
        data class Deleted(val id: String) : ResearchPersistenceEvent()
        data class Error(val message: String) : ResearchPersistenceEvent()
    }

    private val _persistenceEvents = MutableSharedFlow<ResearchPersistenceEvent>(extraBufferCapacity = 4)
    val persistenceEvents: SharedFlow<ResearchPersistenceEvent> = _persistenceEvents.asSharedFlow()

    fun deleteResearch(id: String) {
        viewModelScope.launch {
            runCatching {
                repository.deleteResearchById(id)
            }.onSuccess {
                _persistenceEvents.tryEmit(ResearchPersistenceEvent.Deleted(id))
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _persistenceEvents.tryEmit(
                    ResearchPersistenceEvent.Error("Eroare ștergere Room DB: ${err.message ?: "necunoscută"}")
                )
            }
        }
    }

    fun clearAllResearch() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }

    fun saveSynthesizedResearch(
        title: String,
        targetName: String,
        researchCategory: String,
        summary: String,
        synthesizedDataJson: String,
        confidenceScore: Float,
        sourceCount: Int,
        observerNotes: String = ""
    ) {
        viewModelScope.launch {
            if (!confidenceScore.isFinite() || confidenceScore !in 0f..1f || sourceCount < 0) {
                _persistenceEvents.tryEmit(ResearchPersistenceEvent.Error("Scor sau număr de surse invalid"))
                return@launch
            }
            val safeConfidence = confidenceScore
            val entity = SynthesizedResearchEntity(
                id = UUID.randomUUID().toString(),
                title = title,
                targetName = targetName,
                researchCategory = researchCategory,
                summary = summary,
                synthesizedDataJson = synthesizedDataJson,
                confidenceScore = safeConfidence,
                sourceCount = sourceCount.coerceAtLeast(0),
                observerNotes = observerNotes,
                timestamp = System.currentTimeMillis(),
                isVerified = false,
                isBookmarked = false
            )
            // SYN-330: Emit confirmation only after asynchronous Room persistence completes
            runCatching {
                repository.saveResearch(entity)
            }.onSuccess {
                _persistenceEvents.tryEmit(ResearchPersistenceEvent.Saved(entity.id, entity.title))
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _persistenceEvents.tryEmit(
                    ResearchPersistenceEvent.Error("Eroare salvare Room DB: ${err.message ?: "necunoscută"}")
                )
            }
        }
    }
}
