package com.synthesis.data.local.dao

import androidx.room.*
import com.synthesis.data.local.entity.HypothesisEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HypothesisDao {

    @Query("SELECT * FROM hypotheses WHERE investigationId = :investigationId")
    fun getByInvestigation(investigationId: String): Flow<List<HypothesisEntity>>

    @Upsert
    suspend fun insert(hypothesis: HypothesisEntity)

    @Update
    suspend fun update(hypothesis: HypothesisEntity)

    @Query("DELETE FROM hypotheses WHERE investigationId = :investigationId")
    suspend fun deleteByInvestigation(investigationId: String)
}
