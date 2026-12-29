package com.synthesis.data.local.dao

import androidx.room.*
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface XilonDiscoveryDao {

    @Query("SELECT * FROM xilon_discoveries ORDER BY scannedAt DESC")
    fun getAllDiscoveries(): Flow<List<XilonDiscoveryEntity>>

    @Query("SELECT * FROM xilon_discoveries ORDER BY scannedAt DESC")
    suspend fun getDiscoveriesList(): List<XilonDiscoveryEntity>

    @Query("SELECT * FROM xilon_discoveries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): XilonDiscoveryEntity?

    @Query("SELECT * FROM xilon_discoveries WHERE ticId = :ticId ORDER BY scannedAt DESC, id DESC")
    suspend fun getAllByTicId(ticId: String): List<XilonDiscoveryEntity>

    @Query("SELECT * FROM xilon_discoveries WHERE ticId = :ticId ORDER BY scannedAt DESC, id DESC LIMIT 1")
    suspend fun getByTicId(ticId: String): XilonDiscoveryEntity?

    @Upsert
    suspend fun insertDiscovery(entity: XilonDiscoveryEntity): Long

    @Query("DELETE FROM xilon_discoveries WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("SELECT * FROM xilon_discoveries ORDER BY scannedAt DESC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun exportPage(limit: Int, offset: Long): List<XilonDiscoveryEntity>

    @Query("SELECT COUNT(*) FROM xilon_discoveries")
    suspend fun exportCount(): Long
}
