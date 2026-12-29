package com.synthesis.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Upsert
import androidx.room.Query
import com.synthesis.data.local.entity.PureTicEntity
import kotlinx.coroutines.flow.Flow

data class PureTicPhysicalRow(
    val physicalRowId: Long,
    @Embedded val entity: PureTicEntity,
)

@Dao
interface PureTicDao {

    @Query("SELECT * FROM pure_tic_candidates ORDER BY ingestionTimestamp DESC, rowid ASC")
    fun observeAll(): Flow<List<PureTicEntity>>

    @Query("SELECT * FROM pure_tic_candidates ORDER BY ingestionTimestamp DESC, rowid ASC")
    suspend fun getAll(): List<PureTicEntity>

    @Query("""SELECT rowid AS physicalRowId, * FROM pure_tic_candidates
              WHERE isLiveIngested = 1 ORDER BY rowid ASC LIMIT :pageSize""")
    suspend fun readFirstLivePhysicalPage(pageSize: Int): List<PureTicPhysicalRow>

    @Query("""SELECT rowid AS physicalRowId, * FROM pure_tic_candidates
              WHERE isLiveIngested = 1 AND rowid > :afterRowId ORDER BY rowid ASC LIMIT :pageSize""")
    suspend fun readNextLivePhysicalPage(afterRowId: Long, pageSize: Int): List<PureTicPhysicalRow>

    @Upsert
    suspend fun insertAll(candidates: List<PureTicEntity>)

    @Upsert
    suspend fun insert(candidate: PureTicEntity)

    @Query("SELECT * FROM pure_tic_candidates WHERE ticId = :ticId AND isLiveIngested = 1 ORDER BY ingestionTimestamp DESC LIMIT 1")
    suspend fun getByTicId(ticId: String): PureTicEntity?

    @Query("SELECT * FROM pure_tic_candidates WHERE ticId = :ticId ORDER BY ingestionTimestamp DESC, rowid ASC")
    suspend fun getAllByTicId(ticId: String): List<PureTicEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM pure_tic_candidates WHERE isLiveIngested = 1 AND sourceKey = :candidateKey)")
    suspend fun containsLiveProviderKey(candidateKey: String): Boolean

    @Query("SELECT DISTINCT sourceKey FROM pure_tic_candidates WHERE isLiveIngested = 1 AND sourceKey IN (:keys)")
    suspend fun liveProviderKeys(keys: List<String>): List<String>

    @Query("SELECT COUNT(*) FROM pure_tic_candidates")
    suspend fun getCount(): Int

    @Query("DELETE FROM pure_tic_candidates WHERE rowid IN (SELECT rowid FROM pure_tic_candidates WHERE isLiveIngested = 1 ORDER BY ingestionTimestamp ASC LIMIT :count)")
    suspend fun deleteOldestLive(count: Int)

    @Query("DELETE FROM pure_tic_candidates")
    suspend fun clearAll()
}
