package com.synthesis.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import kotlinx.coroutines.flow.Flow

// IDs reserved by the removed fabricated seeds; hide them even before legacy cleanup runs.
internal const val LEGACY_FABRICATED_SQL_IDS =
    "'synth_jwst_lhs475b','synth_roman_rl2026','synth_plato_hd189','synth_tess_ocean_koi'"
internal val legacyFabricatedResearchIds = LEGACY_FABRICATED_SQL_IDS.split(',').map { it.trim('\'') }

/**
 * Data Access Object for synthesized astronomical research records.
 * Adheres to reactive Flow streams and non-blocking coroutines.
 */
@Dao
interface SynthesizedResearchDao {

    /** Room invalidates this observable on writes even if the total has not changed. */
    @Query("SELECT COUNT(*) FROM synthesized_research WHERE id NOT IN ($LEGACY_FABRICATED_SQL_IDS)")
    fun observeArchiveCount(): Flow<Long>

    @Query("SELECT * FROM synthesized_research WHERE id = :id AND id NOT IN ($LEGACY_FABRICATED_SQL_IDS)")
    fun getResearchById(id: String): Flow<SynthesizedResearchEntity?>

    @Query("""SELECT COUNT(*) FROM synthesized_research
        WHERE id NOT IN ($LEGACY_FABRICATED_SQL_IDS) AND (:category IS NULL OR researchCategory = :category COLLATE NOCASE)
            AND (:bookmarkedOnly = 0 OR isBookmarked = 1)""")
    suspend fun countScope(category: String?, bookmarkedOnly: Boolean): Long

    @Query("""SELECT * FROM synthesized_research
        WHERE id NOT IN ($LEGACY_FABRICATED_SQL_IDS) AND (:category IS NULL OR researchCategory = :category COLLATE NOCASE)
            AND (:bookmarkedOnly = 0 OR isBookmarked = 1)
        ORDER BY timestamp DESC, id DESC LIMIT :limit OFFSET :offset""")
    suspend fun unsearchedPage(category: String?, bookmarkedOnly: Boolean, limit: Int, offset: Long): List<SynthesizedResearchEntity>

    // Do not load JSON/notes for candidates during the scan. Use a fixed-size keyset chunk.
    @Query("""SELECT id, timestamp, title, targetName, summary FROM synthesized_research
        WHERE id NOT IN ($LEGACY_FABRICATED_SQL_IDS) AND (:category IS NULL OR researchCategory = :category COLLATE NOCASE)
            AND (:bookmarkedOnly = 0 OR isBookmarked = 1)
            AND (:lastTime IS NULL OR timestamp < :lastTime OR (timestamp = :lastTime AND id < :lastId))
        ORDER BY timestamp DESC, id DESC LIMIT 96""")
    suspend fun searchChunk(category: String?, bookmarkedOnly: Boolean,
                            lastTime: Long?, lastId: String?): List<ResearchSearchText>

    @Query("SELECT * FROM synthesized_research WHERE id IN (:ids) AND id NOT IN ($LEGACY_FABRICATED_SQL_IDS)")
    suspend fun loadSelectedPage(ids: List<String>): List<SynthesizedResearchEntity>

    /**
     * SQLite's default LIKE/NOCASE folds ASCII only. Preserve the existing
     * literal, case-insensitive Kotlin substring behavior, including RO/IT/DE,
     * over bounded projections and materialize only the selected page of JSON.
     * Counts and rows are from the same Room read transaction.
     */
    @Transaction
    suspend fun readArchivePage(query: String, category: String?, bookmarkedOnly: Boolean, requestedPage: Long): ResearchArchivePage {
        val pageSize = 40
        val safeRequest = requestedPage.coerceIn(0, Long.MAX_VALUE / pageSize)
        if (query.isBlank()) {
            val count = countScope(category, bookmarkedOnly)
            val index = safeRequest.coerceAtMost((count - 1).coerceAtLeast(0) / pageSize)
            return ResearchArchivePage(unsearchedPage(category, bookmarkedOnly, pageSize, index * pageSize), count, index, pageSize)
        }
        val context = currentCoroutineContext()
        val want = ArrayList<String>(pageSize)
        val last = ArrayList<String>(pageSize)
        var matched = 0L
        var cursor: ResearchSearchText? = null
        while (true) {
            context.ensureActive()
            val block = searchChunk(category, bookmarkedOnly, cursor?.timestamp, cursor?.id)
            if (block.isEmpty()) break
            block.forEach { row ->
                context.ensureActive()
                if (row.title.contains(query, ignoreCase = true) ||
                    row.targetName.contains(query, ignoreCase = true) ||
                    row.summary.contains(query, ignoreCase = true)) {
                    if (matched % pageSize == 0L) last.clear()
                    if (matched / pageSize == safeRequest) want += row.id
                    last += row.id
                    matched++
                }
            }
            cursor = block.last()
        }
        val index = safeRequest.coerceAtMost((matched - 1).coerceAtLeast(0) / pageSize)
        val ids = if (index == safeRequest) want else last
        val rows = if (ids.isEmpty()) emptyList() else {
            val byId = loadSelectedPage(ids).associateBy { it.id }
            ids.map(byId::getValue)
        }
        return ResearchArchivePage(rows, matched, index, pageSize)
    }

    // SYN-470: Prevent silent overwrite of an existing research record with the same ID; use updateResearch for intentional edits.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertResearch(research: SynthesizedResearchEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(researchList: List<SynthesizedResearchEntity>)

    @Update
    suspend fun updateResearch(research: SynthesizedResearchEntity)

    @Query("UPDATE synthesized_research SET isBookmarked = NOT isBookmarked WHERE id = :id AND id NOT IN ($LEGACY_FABRICATED_SQL_IDS)")
    suspend fun toggleBookmark(id: String): Int

    @Delete
    suspend fun deleteResearch(research: SynthesizedResearchEntity)

    @Query("DELETE FROM synthesized_research WHERE id = :id")
    suspend fun deleteResearchById(id: String)

    @Query("DELETE FROM synthesized_research")
    suspend fun clearAllResearch()
}


data class ResearchSearchText(val id: String, val timestamp: Long, val title: String, val targetName: String, val summary: String)

data class ResearchArchivePage(val rows: List<SynthesizedResearchEntity>, val totalMatches: Long, val index: Long, val size: Int) {
    val hasPrevious: Boolean get() = index > 0
    val hasNext: Boolean get() = index < (totalMatches - 1).coerceAtLeast(0) / size
}
