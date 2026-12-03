package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Insert suspend fun insert(item: MediaEntity)
    @Query("SELECT * FROM media WHERE id = :id") suspend fun find(id: String): MediaEntity?
    @Query("UPDATE media SET trashedAt = :deletedAt WHERE id = :id")
    suspend fun setTrashed(id: String, deletedAt: Long?)
    @Query("SELECT COUNT(*) FROM media WHERE trashedAt IS NULL") suspend fun activeCount(): Int
    @Query("SELECT COUNT(*) FROM media WHERE trashedAt IS NULL") fun observeActiveCount(): Flow<Int>
}
