package com.synthesis.viewmodel

import androidx.lifecycle.ViewModel
import com.synthesis.data.local.dao.ResearchArchivePage
import com.synthesis.data.local.dao.legacyFabricatedResearchIds
import com.synthesis.data.repository.isStrictResearchJsonObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    data class ArchiveRequest(
        val query: String = "",
        val category: String? = null,
        val bookmarkedOnly: Boolean = false,
        val page: Long = 0,
        val reload: Long = 0
    )

    data class ArchiveResult(val request: ArchiveRequest, val page: ResearchArchivePage? = null, val failed: Boolean = false)

    private val _archiveRequest = MutableStateFlow(ArchiveRequest())
    val archiveRequest: StateFlow<ArchiveRequest> = _archiveRequest.asStateFlow()
    val archiveCount = repository.archiveCount.map<Long, Long?> { it }.catch { emit(null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val archiveResult: StateFlow<ArchiveResult> = _archiveRequest.flatMapLatest { request ->
        repository.archiveCount.mapLatest {
            ArchiveResult(request, repository.readArchivePage(request.query, request.category, request.bookmarkedOnly, request.page))
        }.onStart { emit(ArchiveResult(request)) }
            .catch { emit(ArchiveResult(request, failed = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ArchiveResult(ArchiveRequest()))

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
        val failedIds = mutableListOf<String>()
        var lastError: Throwable? = null
        legacyFabricatedResearchIds.forEach { id ->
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
        _archiveRequest.update { it.copy(query = newQuery, page = 0) }
    }

    fun onCategorySelected(category: String?) {
        _archiveRequest.update { it.copy(category = category.takeUnless { value -> it.category == value }, page = 0) }
    }

    fun onToggleBookmarkFilter() {
        _archiveRequest.update { it.copy(bookmarkedOnly = !it.bookmarkedOnly, page = 0) }
    }

    fun resetFilters() {
        _archiveRequest.update { it.copy(query = "", category = null, bookmarkedOnly = false, page = 0) }
    }

    fun goToPage(index: Long) {
        _archiveRequest.update { it.copy(page = index.coerceAtLeast(0)) }
    }

    fun retryArchive() {
        _archiveRequest.update { it.copy(reload = it.reload + 1) }
    }

    fun toggleBookmark(id: String) {
        viewModelScope.launch {
            runCatching { repository.toggleBookmark(id) }
                .onSuccess { updated ->
                    if (!updated) _persistenceEvents.tryEmit(ResearchPersistenceEvent.Error("Raportul nu mai există"))
                }
                .onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _persistenceEvents.tryEmit(ResearchPersistenceEvent.Error("Eroare actualizare favorite"))
                }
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
            if (!isStrictResearchJsonObject(synthesizedDataJson)) {
                _persistenceEvents.tryEmit(ResearchPersistenceEvent.Error("Datele de sinteză trebuie să fie un obiect JSON valid."))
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
