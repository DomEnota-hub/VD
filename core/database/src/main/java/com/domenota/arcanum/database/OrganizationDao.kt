package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface OrganizationDao {
    @Insert suspend fun insertCategory(category: CategoryEntity)
    @Query("DELETE FROM categories WHERE id = :id") suspend fun deleteCategory(id: String)
    @Insert suspend fun insertTag(tag: TagEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addTag(link: MediaTagEntity)
    @Query("SELECT tagId FROM media_tags WHERE mediaId = :mediaId ORDER BY tagId")
    suspend fun tagIds(mediaId: String): List<String>
}
