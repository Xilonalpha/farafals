package com.synthesis.data.repository

import com.synthesis.data.local.dao.ResearchArchivePage
import com.synthesis.data.local.dao.SynthesizedResearchDao
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository abstracting Room database operations for synthesized research data.
 */
@Singleton
class SynthesizedResearchRepository @Inject constructor(
    private val synthesizedResearchDao: SynthesizedResearchDao
) {
    val archiveCount: Flow<Long> = synthesizedResearchDao.observeArchiveCount()

    fun getResearchById(id: String): Flow<SynthesizedResearchEntity?> =
        synthesizedResearchDao.getResearchById(id)

    suspend fun readArchivePage(query: String, category: String?, bookmarkedOnly: Boolean, requestedPage: Long): ResearchArchivePage =
        synthesizedResearchDao.readArchivePage(query, category, bookmarkedOnly, requestedPage)

    suspend fun saveResearch(research: SynthesizedResearchEntity) =
        synthesizedResearchDao.insertResearch(research)

    suspend fun saveAllResearch(researchList: List<SynthesizedResearchEntity>) =
        synthesizedResearchDao.insertAll(researchList)

    suspend fun updateResearch(research: SynthesizedResearchEntity) =
        synthesizedResearchDao.updateResearch(research)

    suspend fun toggleBookmark(id: String): Boolean =
        synthesizedResearchDao.toggleBookmark(id) == 1

    suspend fun deleteResearch(research: SynthesizedResearchEntity) =
        synthesizedResearchDao.deleteResearch(research)

    suspend fun deleteResearchById(id: String) =
        synthesizedResearchDao.deleteResearchById(id)

    suspend fun clearAll() =
        synthesizedResearchDao.clearAllResearch()
}
