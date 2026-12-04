package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AnnotationDao {
    @Query("SELECT * FROM video_markers WHERE mediaId=:id ORDER BY startMs,id") abstract fun markers(id: String): Flow<List<VideoMarkerEntity>>
    @Query("SELECT * FROM pdf_bookmarks WHERE mediaId=:id ORDER BY page,offset,id") abstract fun bookmarks(id: String): Flow<List<PdfBookmarkEntity>>
    @Query("SELECT * FROM view_states WHERE mediaId=:id") abstract suspend fun viewState(id: String): ViewStateEntity?
    @Upsert protected abstract suspend fun upsertViewState(row: ViewStateEntity)
    @Upsert protected abstract suspend fun upsertMarker(row: VideoMarkerEntity)
    @Upsert protected abstract suspend fun upsertBookmark(row: PdfBookmarkEntity)
    @Query("SELECT * FROM media WHERE id=:id AND trashedAt IS NULL") protected abstract suspend fun active(id: String): MediaEntity?
    @Query("DELETE FROM video_markers WHERE id=:id AND mediaId=:media") protected abstract suspend fun deleteMarkerRow(id: String,media: String): Int
    @Query("DELETE FROM pdf_bookmarks WHERE id=:id AND mediaId=:media") protected abstract suspend fun deleteBookmarkRow(id: String,media: String): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addMarkerTag(row: MarkerTagEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addMarkerPerson(row: MarkerPersonEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun addBookmarkTag(row: BookmarkTagEntity)
    @Transaction
    open suspend fun saveMarker(row: VideoMarkerEntity, authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        val media=requireNotNull(active(row.mediaId));require(media.kind=="VIDEO")
        val duration=requireNotNull(media.durationMs)
        require(row.startMs>=0 && row.startMs<=duration && (row.endMs==null || row.endMs in row.startMs..duration))
        require(catalogName(row.name).length in 1..250 && row.description.length<=8000)
        upsertMarker(row.copy(name=catalogName(row.name))); requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun saveBookmark(row: PdfBookmarkEntity, pageCount: Int, authorized: () -> Boolean) {
        requireCatalogAccess(authorized); require(active(row.mediaId)?.kind=="PDF")
        require(row.page in 0 until pageCount && row.offset.isFinite() && row.offset in 0f..1f && row.zoom.isFinite() && row.zoom in 1f..5f)
        require(catalogName(row.name).length in 1..250 && row.description.length<=8000)
        upsertBookmark(row.copy(name=catalogName(row.name)));requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun removeAnnotation(kind: String,id: String,media: String,authorized: () -> Boolean) {
        requireCatalogAccess(authorized); requireNotNull(active(media))
        when(kind) { "VIDEO" -> deleteMarkerRow(id,media); "PDF" -> deleteBookmarkRow(id,media); else -> error("Unknown annotation") }
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun savePdfPosition(id: String,page: Int,pageCount: Int,offset: Float,zoom: Float,now: Long,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);require(active(id)?.kind=="PDF")
        require(page in 0 until pageCount && offset.isFinite() && offset in 0f..1f && zoom.isFinite() && zoom in 1f..5f)
        val old=viewState(id) ?: ViewStateEntity(id)
        upsertViewState(old.copy(pdfPage=page,pdfOffset=offset,pdfZoom=zoom,lastViewedAt=now));requireCatalogAccess(authorized)
    }
    /** Only elapsed normal playback is accumulated; seeks/fragments pass zero. */
    @Transaction
    open suspend fun recordPlayback(id: String,elapsed: Long,duration: Long,now: Long,normal: Boolean,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);require(active(id)?.kind=="VIDEO" && duration>0 && elapsed in 0..10_000)
        val old=viewState(id) ?: ViewStateEntity(id)
        val total=if(normal) (old.viewedMillis+elapsed).coerceAtMost(duration) else old.viewedMillis
        upsertViewState(old.copy(viewedMillis=total,watched=old.watched || total.toDouble()/duration>=.95,lastViewedAt=now))
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun setWatched(id: String,value: Boolean,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);requireNotNull(active(id))
        upsertViewState((viewState(id) ?: ViewStateEntity(id)).copy(watched=value));requireCatalogAccess(authorized)
    }
}
