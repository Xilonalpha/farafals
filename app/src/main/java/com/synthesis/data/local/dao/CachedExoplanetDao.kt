package com.synthesis.data.local.dao

import androidx.room.Dao
import androidx.room.Upsert
import androidx.room.Query
import com.synthesis.data.local.entity.CachedExoplanetEntity

@Dao
interface CachedExoplanetDao {

    @Upsert
    suspend fun insertAll(candidates: List<CachedExoplanetEntity>)

    @Query("SELECT * FROM cached_exoplanets ORDER BY worthInvestigatingScore DESC LIMIT 500")
    suspend fun getCachedCandidates(): List<CachedExoplanetEntity>

    @Query("SELECT * FROM cached_exoplanets ORDER BY cachedAt DESC")
    suspend fun getAllCachedCandidates(): List<CachedExoplanetEntity>

    @Query("SELECT COUNT(*) FROM cached_exoplanets")
    suspend fun getCount(): Int

    /**
     * SYN-511/512: Prune strictly by cache recency (cachedAt DESC) using the actual row identity so recent low-score targets are never evicted ahead of
     * stale entries and distinct catalogs never collide.
     */
    @Query(
        "DELETE FROM cached_exoplanets WHERE rowid NOT IN (" +
            "SELECT rowid FROM cached_exoplanets " +
            "ORDER BY cachedAt DESC, rowid DESC LIMIT 500)"
    )
    suspend fun trimToMax500()

    @Query("DELETE FROM cached_exoplanets")
    suspend fun clearAll()
}

/**
 * SYN-510: Explicit subset labeling when displaying the top-500 cached candidates out of a larger local store.
 */
fun formatCachedCatalogSubsetLabel(displayedCount: Int, totalStoredCount: Int): String {
    return if (totalStoredCount > displayedCount) {
        "Subset afișat: top $displayedCount după scor din $totalStoredCount obiecte în cache (catalog incomplet)"
    } else {
        "Catalog local complet: $displayedCount din $totalStoredCount obiecte"
    }
}
