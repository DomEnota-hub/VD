package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class CatalogRowBounds(val firstId: Long?, val lastId: Long?)

data class MaterialWarningTag(val mediaId: String, val id: String, val name: String)

@Dao
interface MediaDao {
    @Insert suspend fun insert(item: MediaEntity)
    @Query("SELECT * FROM media WHERE id = :id") suspend fun find(id: String): MediaEntity?
    @Query("UPDATE media SET trashedAt = :deletedAt WHERE id = :id")
    suspend fun setTrashed(id: String, deletedAt: Long?)
    @Query("""SELECT * FROM media WHERE kind='VIDEO' AND trashedAt IS NULL AND sha256 IS NOT NULL
        AND (:after IS NULL OR id>:after) AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')
        ORDER BY id LIMIT :limit""")
    suspend fun previewCandidates(after:String?=null,limit:Int=100):List<MediaEntity>
    // Read-only diagnosis, including legacy videos without a recorded hash.
    @Query("""SELECT * FROM media WHERE kind='VIDEO' AND trashedAt IS NULL
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')
        ORDER BY id""")
    suspend fun integrityCandidates():List<MediaEntity>
    @Query("""SELECT * FROM media WHERE id=:id AND kind='VIDEO' AND trashedAt IS NULL
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')""")
    suspend fun integrityCandidate(id:String):MediaEntity?
    @Query("SELECT COUNT(*) FROM media WHERE trashedAt IS NULL") suspend fun activeCount(): Int
    @Query("SELECT COUNT(*) FROM media WHERE trashedAt IS NULL") fun observeActiveCount(): Flow<Int>

    /** Only generated bound queries from LibraryQuery; never accept SQL from intents or UI. */
    @RawQuery(observedEntities = [MediaEntity::class, CategoryEntity::class, TagEntity::class, MediaTagEntity::class,
        CollectionEntity::class, MediaCollectionEntity::class, PersonEntity::class, MediaPersonEntity::class,CollectionPersonEntity::class,
        VideoMarkerEntity::class, PdfBookmarkEntity::class, ViewStateEntity::class, MediaSearchEntity::class, PrivateRemovalEntity::class, TagAliasEntity::class, PersonAliasEntity::class, MarkerTagEntity::class, MarkerPersonEntity::class, BookmarkTagEntity::class])
    fun libraryPages(query: SupportSQLiteQuery): PagingSource<Int, MediaEntity>

    @RawQuery(observedEntities = [MediaEntity::class, CategoryEntity::class, TagEntity::class, MediaTagEntity::class,
        CollectionEntity::class, MediaCollectionEntity::class, PersonEntity::class, MediaPersonEntity::class,CollectionPersonEntity::class,
        VideoMarkerEntity::class, PdfBookmarkEntity::class, ViewStateEntity::class, MediaSearchEntity::class, PrivateRemovalEntity::class, TagAliasEntity::class, PersonAliasEntity::class, MarkerTagEntity::class, MarkerPersonEntity::class, BookmarkTagEntity::class])
    fun observeLibraryCount(query: SupportSQLiteQuery): Flow<Int>

    @RawQuery(observedEntities = [MediaEntity::class, PrivateRemovalEntity::class, TagEntity::class, MediaTagEntity::class,
        MediaPersonEntity::class, CollectionPersonEntity::class, MediaCollectionEntity::class,
        VideoMarkerEntity::class, MarkerPersonEntity::class, MarkerTagEntity::class, PdfBookmarkEntity::class, BookmarkTagEntity::class])
    fun observeActorTagCounts(query: SupportSQLiteQuery): Flow<List<ActorTagCount>>

    @RawQuery
    suspend fun libraryCount(query: SupportSQLiteQuery): Int

    @RawQuery suspend fun libraryRows(query: SupportSQLiteQuery): List<MediaEntity>

    @Query("""SELECT (SELECT rowid FROM media ORDER BY rowid LIMIT 1) AS firstId,
        (SELECT rowid FROM media ORDER BY rowid DESC LIMIT 1) AS lastId""")
    suspend fun catalogRowBounds(): CatalogRowBounds

    @Query("""SELECT l.mediaId, t.id, t.name FROM media_tags l
        JOIN tags t ON t.id=l.tagId
        WHERE l.mediaId IN (:mediaIds) AND t.warning=1
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=l.mediaId AND r.state='PENDING')
        ORDER BY l.mediaId,t.normalizedName,t.id""")
    fun observeMaterialWarningTags(mediaIds: Set<String>): Flow<List<MaterialWarningTag>>

    /** Local viewer resume only; never modify a trashed item or its original bytes. */
    @Query("""UPDATE media SET positionMs = :position, durationMs = :duration
        WHERE id = :id AND kind = 'VIDEO' AND trashedAt IS NULL
        AND :position >= 0 AND :duration > 0 AND :position <= :duration""")
    suspend fun saveVideoPosition(id: String, position: Long, duration: Long): Int

    @Query("""UPDATE media SET coverTimeMs=:time,coverRevision=:revision
        WHERE id=:id AND sha256=:sha AND sizeBytes=:size AND kind='VIDEO' AND trashedAt IS NULL AND coverRevision=:expected
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')""")
    suspend fun updateVideoCover(id:String,sha:String,size:Long,expected:Long,time:Long?,revision:Long):Int

    @Query("""UPDATE media SET previewPlan=:plan WHERE id=:id AND sha256=:sha AND sizeBytes=:size AND kind='VIDEO'
        AND trashedAt IS NULL AND (previewPlan IS :expected)
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')""")
    suspend fun updateVideoPreviewPlan(id:String,sha:String,size:Long,expected:String?,plan:String):Int

    @Query("""UPDATE media SET pdfCoverSpec=:spec,coverRevision=coverRevision+1
        WHERE id=:id AND (sha256 IS :sha) AND sizeBytes=:size AND kind='PDF' AND trashedAt IS NULL AND coverRevision=:expected
        AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')""")
    suspend fun updatePdfCover(id:String,sha:String?,size:Long,expected:Long,spec:String?):Int

    @Query("""UPDATE media SET continueHidden=:hidden WHERE id=:id AND trashedAt IS NULL
        AND kind IN ('VIDEO','PDF') AND continueHidden!=:hidden""")
    suspend fun setContinueHidden(id:String,hidden:Boolean):Int

    @Query("""UPDATE media SET continueHidden=1 WHERE trashedAt IS NULL AND continueHidden=0
        AND ((kind='VIDEO' AND positionMs>0 AND NOT EXISTS(SELECT 1 FROM view_states v WHERE v.mediaId=media.id AND v.watched=1))
        OR (kind='PDF' AND (positionMs>0 OR EXISTS(SELECT 1 FROM view_states v WHERE v.mediaId=media.id AND v.pdfPage>0))))""")
    suspend fun clearContinueList():Int

    @Query("UPDATE media SET favorite = :favorite WHERE id = :id AND trashedAt IS NULL")
    suspend fun setActiveFavorite(id: String, favorite: Boolean): Int
}
