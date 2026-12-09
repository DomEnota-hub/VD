package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AnnotationDao {
    @RawQuery(observedEntities=[MediaEntity::class,VideoMarkerEntity::class,PdfBookmarkEntity::class,
        MarkerTagEntity::class,MarkerPersonEntity::class,BookmarkTagEntity::class,TagEntity::class,PersonEntity::class,TagAliasEntity::class,PersonAliasEntity::class,AnnotationSearchEntity::class,CategoryEntity::class,MediaTagEntity::class,MediaPersonEntity::class,CollectionPersonEntity::class,CollectionEntity::class,MediaCollectionEntity::class,ViewStateEntity::class])
    abstract fun rows(query: androidx.sqlite.db.SupportSQLiteQuery): Flow<List<AnnotationRow>>

    @Query("SELECT * FROM video_markers WHERE mediaId=:id ORDER BY startMs,id") abstract fun markers(id: String): Flow<List<VideoMarkerEntity>>
    @Query("SELECT * FROM pdf_bookmarks WHERE mediaId=:id ORDER BY page,offset,id") abstract fun bookmarks(id: String): Flow<List<PdfBookmarkEntity>>
    @Query("SELECT * FROM pdf_bookmarks WHERE mediaId=:id ORDER BY page,offset,id LIMIT :limit OFFSET :offset")
    abstract fun bookmarkPage(id: String,limit: Int=200,offset: Int=0): Flow<List<PdfBookmarkEntity>>
    @Query("SELECT * FROM pdf_bookmarks WHERE id=:id") abstract suspend fun bookmark(id: String): PdfBookmarkEntity?
    @Query("SELECT * FROM video_markers WHERE id=:id") abstract suspend fun marker(id: String): VideoMarkerEntity?
    @Query("SELECT tagId FROM bookmark_tags WHERE bookmarkId=:id ORDER BY tagId") abstract suspend fun bookmarkTagIds(id: String): List<String>
    @Query("DELETE FROM bookmark_tags WHERE bookmarkId=:id AND tagId=:tag") abstract suspend fun removeBookmarkTag(id: String,tag: String): Int
    @Query("SELECT * FROM video_markers WHERE mediaId=:id ORDER BY startMs,id LIMIT :limit OFFSET :offset")
    abstract fun markerPage(id: String,limit: Int=200,offset: Int=0): Flow<List<VideoMarkerEntity>>
    @Query("SELECT * FROM video_markers WHERE mediaId=:id ORDER BY ABS(startMs-:position),id LIMIT :limit OFFSET :offset")
    abstract fun nearestMarkers(id: String,position: Long,limit: Int=200,offset: Int=0): Flow<List<VideoMarkerEntity>>
    @Query("SELECT CAST((startMs*1.0/:duration)*1000 AS INTEGER) AS bin,COUNT(*) AS count FROM video_markers WHERE mediaId=:id GROUP BY bin ORDER BY bin")
    abstract fun markerBins(id: String,duration: Long): Flow<List<MarkerBin>>
    @Query("SELECT tagId FROM marker_tags WHERE markerId=:id ORDER BY tagId") abstract suspend fun markerTagIds(id: String): List<String>
    @Query("SELECT personId FROM marker_people WHERE markerId=:id ORDER BY personId") abstract suspend fun markerPersonIds(id: String): List<String>
    @Query("DELETE FROM marker_tags WHERE markerId=:id AND tagId=:tag") abstract suspend fun removeMarkerTag(id: String,tag: String): Int
    @Query("DELETE FROM marker_people WHERE markerId=:id AND personId=:person") abstract suspend fun removeMarkerPerson(id: String,person: String): Int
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
        require(row.startMs>=0 && row.startMs<=duration && (row.endMs==null || row.endMs>row.startMs && row.endMs<=duration))
        require(catalogName(row.name).length in 1..250 && row.description.length<=8000)
        upsertMarker(row.copy(name=catalogName(row.name),searchText=catalogKey(row.name+" "+row.description))); requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun saveBookmark(row: PdfBookmarkEntity, pageCount: Int, authorized: () -> Boolean) {
        requireCatalogAccess(authorized); require(active(row.mediaId)?.kind=="PDF")
        require(row.panX.isFinite() && row.panY.isFinite() && row.panX in -1f..1f && row.panY in -1f..1f)
        require(row.page in 0 until pageCount && row.offset.isFinite() && row.offset in 0f..1f && row.zoom.isFinite() && row.zoom in 1f..5f)
        require(catalogName(row.name).length in 1..250 && row.description.length<=8000)
        upsertBookmark(row.copy(name=catalogName(row.name),searchText=catalogKey(row.name+" "+row.description)));requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun removeAnnotation(kind: String,id: String,media: String,authorized: () -> Boolean) {
        requireCatalogAccess(authorized); requireNotNull(active(media))
        when(kind) { "VIDEO" -> deleteMarkerRow(id,media); "PDF" -> deleteBookmarkRow(id,media); else -> error("Unknown annotation") }
        requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun savePdfPosition(id: String,page: Int,pageCount: Int,offset: Float,zoom: Float,now: Long,authorized: () -> Boolean,panX: Float=0f,panY: Float=0f,presentation:PdfDocumentPresentation?=null,rememberScale:Boolean=true,expectedSha:String?=null) {
        requireCatalogAccess(authorized);val current=requireNotNull(active(id));require(current.kind=="PDF")
        if(expectedSha!=null)check(current.sha256==expectedSha && (current.pageCount==null || current.pageCount==pageCount)){"PDF_VIEWER_SOURCE_CHANGED"}
        require(panX.isFinite() && panY.isFinite() && panX in -1f..1f && panY in -1f..1f)
        require(page in 0 until pageCount && offset.isFinite() && offset in 0f..1f && zoom.isFinite() && zoom in 1f..5f)
        val old=viewState(id) ?: ViewStateEntity(id)
        upsertViewState(old.copy(pdfPage=page,pdfOffset=offset,pdfZoom=if(rememberScale)zoom else old.pdfZoom,pdfPanX=if(rememberScale)panX else old.pdfPanX,pdfPanY=if(rememberScale)panY else old.pdfPanY,pdfPresentation=presentation?.encode() ?: old.pdfPresentation,lastViewedAt=now));requireCatalogAccess(authorized)
    }
    @Query("SELECT * FROM viewed_intervals WHERE mediaId=:id AND endMs>=:start AND startMs<=:end ORDER BY startMs")
    protected abstract suspend fun overlapping(id: String,start: Long,end: Long): List<ViewedIntervalEntity>
    @Query("DELETE FROM viewed_intervals WHERE mediaId=:id AND endMs>=:start AND startMs<=:end")
    protected abstract suspend fun removeOverlapping(id: String,start: Long,end: Long)
    @Query("DELETE FROM viewed_intervals WHERE mediaId=:id") protected abstract suspend fun clearCoverage(id: String)
    @Insert protected abstract suspend fun insertInterval(row: ViewedIntervalEntity)
    @Query("SELECT COALESCE(SUM(endMs-startMs),0) FROM viewed_intervals WHERE mediaId=:id")
    protected abstract suspend fun coveredMillis(id: String): Long
    /** Unique normal playback coverage: replaying one segment cannot mark a whole video. */
    @Transaction
    open suspend fun recordPlaybackRange(id: String,start: Long,end: Long,duration: Long,now: Long,normal: Boolean,authorized: ()->Boolean) {
        requireCatalogAccess(authorized);require(active(id)?.kind=="VIDEO")
        require(duration>0 && start>=0 && end>=start && end<=duration && end-start<=15000)
        val old=viewState(id) ?: ViewStateEntity(id)
        if(normal && end>start) {
            val overlaps=overlapping(id,start,end)
            val left=minOf(start,overlaps.minOfOrNull {it.startMs} ?: start)
            val right=maxOf(end,overlaps.maxOfOrNull {it.endMs} ?: end)
            removeOverlapping(id,left,right);insertInterval(ViewedIntervalEntity(id,left,right))
        }
        val total=coveredMillis(id).coerceAtMost(duration)
        upsertViewState(old.copy(viewedMillis=total,watched=old.watched || total.toDouble()/duration>=.95,lastViewedAt=now))
        requireCatalogAccess(authorized)
    }
    /** Only elapsed normal playback is accumulated; seeks/fragments pass zero. */
    @Transaction
    open suspend fun recordPlayback(id: String,elapsed: Long,duration: Long,now: Long,normal: Boolean,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);require(active(id)?.kind=="VIDEO" && duration>0 && elapsed in 0..10_000)
        val old=viewState(id) ?: ViewStateEntity(id)
        val total=if(normal) (old.viewedMillis+elapsed).coerceAtMost(duration) else old.viewedMillis
        upsertViewState(old.copy(viewedMillis=total,watched=old.watched,lastViewedAt=now))
        requireCatalogAccess(authorized)
    }
    @Query("UPDATE pdf_bookmarks SET favorite=:value WHERE id=:id")
    protected abstract suspend fun updateBookmarkFavorite(id: String,value: Boolean)
    @Transaction
    open suspend fun setBookmarkFavorite(id: String,value: Boolean,authorized: ()->Boolean) {
        requireCatalogAccess(authorized);val row=requireNotNull(bookmark(id));require(active(row.mediaId)?.kind=="PDF")
        updateBookmarkFavorite(id,value);requireCatalogAccess(authorized)
    }
    @Transaction
    open suspend fun setWatched(id: String,value: Boolean,authorized: () -> Boolean) {
        requireCatalogAccess(authorized);requireNotNull(active(id))
        if(!value)clearCoverage(id)
        upsertViewState((viewState(id) ?: ViewStateEntity(id)).copy(watched=value,viewedMillis=if(value)(viewState(id)?.viewedMillis ?: 0) else 0));requireCatalogAccess(authorized)
    }
}

data class MarkerBin(val bin: Int,val count: Int)
