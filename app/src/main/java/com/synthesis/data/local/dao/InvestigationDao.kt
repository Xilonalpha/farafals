package com.synthesis.data.local.dao

import androidx.room.*
import com.synthesis.data.local.entity.InvestigationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InvestigationDao {

    @Query("SELECT * FROM investigations ORDER BY updatedAt DESC")
    fun getAll(): Flow<List<InvestigationEntity>>

    @Query("SELECT * FROM investigations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): InvestigationEntity?

    @Upsert
    suspend fun insert(investigation: InvestigationEntity)

    @Update
    suspend fun update(investigation: InvestigationEntity)

    @Query("DELETE FROM investigations WHERE id = :id AND NOT EXISTS (SELECT 1 FROM observations WHERE investigationId = :id) AND NOT EXISTS (SELECT 1 FROM anomalies WHERE investigationId = :id) AND NOT EXISTS (SELECT 1 FROM hypotheses WHERE investigationId = :id) AND NOT EXISTS (SELECT 1 FROM evidence_nodes WHERE investigationId = :id) AND NOT EXISTS (SELECT 1 FROM discoveries WHERE investigationId = :id)")
    suspend fun deleteById(id: String): Int

    @Query("SELECT * FROM investigations ORDER BY updatedAt DESC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun exportPage(limit: Int, offset: Long): List<InvestigationEntity>

    @Query("SELECT COUNT(*) FROM investigations")
    suspend fun exportCount(): Long
}
