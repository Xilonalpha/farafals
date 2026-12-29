package com.synthesis.data.local.dao

import androidx.room.*
import com.synthesis.data.local.entity.ObservationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ObservationDao {

    @Query("SELECT * FROM observations WHERE investigationId = :investigationId ORDER BY timestamp DESC")
    fun getByInvestigation(investigationId: String): Flow<List<ObservationEntity>>

    @Upsert
    suspend fun insert(observation: ObservationEntity)

    @Upsert
    suspend fun insertAll(observations: List<ObservationEntity>)

    @Query("DELETE FROM observations WHERE investigationId = :investigationId")
    suspend fun deleteByInvestigation(investigationId: String)
}
