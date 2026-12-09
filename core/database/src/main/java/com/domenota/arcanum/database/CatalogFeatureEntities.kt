package com.domenota.arcanum.database

import androidx.room.*

@Entity(tableName = "collections", foreignKeys = [ForeignKey(entity = CollectionEntity::class,
    parentColumns = ["id"], childColumns = ["parentId"], onDelete = ForeignKey.SET_NULL)], indices = [Index("parentId")])
data class CollectionEntity(@PrimaryKey val id: String, val name: String, val kind: String = "PLAIN",
    val description: String = "", val parentId: String? = null, val coverMediaId: String? = null, val sortOrder: Long = 0,
    val normalizedName: String = "", @ColumnInfo(defaultValue = "'SEASONS'") val cycleLayout: String = "SEASONS")

@Entity(tableName = "media_collections", primaryKeys = ["mediaId", "collectionId"], foreignKeys = [
    ForeignKey(entity = MediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = CollectionEntity::class, parentColumns = ["id"], childColumns = ["collectionId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("collectionId")])
data class MediaCollectionEntity(val mediaId: String, val collectionId: String, val ordinal: Long = 0,
    val season: Int? = null, val episode: Int? = null)

@Entity(tableName = "people", indices = [Index("normalizedName")])
data class PersonEntity(@PrimaryKey val id: String, val name: String, val normalizedName: String,
    val description: String = "", val portraitStorageName: String? = null,val createdAt:Long?=System.currentTimeMillis())

@Entity(tableName = "media_people", primaryKeys = ["mediaId", "personId"], foreignKeys = [
    ForeignKey(entity = MediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("personId")])
data class MediaPersonEntity(val mediaId: String, val personId: String)

@Entity(tableName = "tag_aliases", primaryKeys = ["tagId", "normalizedName"], foreignKeys = [
    ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("normalizedName")])
data class TagAliasEntity(val tagId: String, val normalizedName: String, val name: String)

@Entity(tableName = "person_aliases", primaryKeys = ["personId", "normalizedName"], foreignKeys = [
    ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("normalizedName")])
data class PersonAliasEntity(val personId: String, val normalizedName: String, val name: String)

@Entity(tableName = "video_markers", foreignKeys = [ForeignKey(entity = MediaEntity::class,
    parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE)], indices = [Index("mediaId")])
data class VideoMarkerEntity(@PrimaryKey val id: String, val mediaId: String, val name: String,
    val startMs: Long, val endMs: Long? = null, val description: String = "", val favorite: Boolean = false,
    val searchText: String = "", val createdAt: Long = 0)

@Entity(tableName = "marker_tags", primaryKeys = ["markerId", "tagId"], foreignKeys = [
    ForeignKey(entity = VideoMarkerEntity::class, parentColumns = ["id"], childColumns = ["markerId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("tagId")])
data class MarkerTagEntity(val markerId: String, val tagId: String)

@Entity(tableName = "marker_people", primaryKeys = ["markerId", "personId"], foreignKeys = [
    ForeignKey(entity = VideoMarkerEntity::class, parentColumns = ["id"], childColumns = ["markerId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = PersonEntity::class, parentColumns = ["id"], childColumns = ["personId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("personId")])
data class MarkerPersonEntity(val markerId: String, val personId: String)

@Entity(tableName = "pdf_bookmarks", foreignKeys = [ForeignKey(entity = MediaEntity::class,
    parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE)], indices = [Index("mediaId")])
data class PdfBookmarkEntity(@PrimaryKey val id: String, val mediaId: String, val name: String, val page: Int,
    val offset: Float = 0f, val zoom: Float = 1f, val description: String = "", val favorite: Boolean = false,
    val panX: Float = 0f, val panY: Float = 0f, val searchText: String = "", val createdAt: Long = 0)

@Entity(tableName = "bookmark_tags", primaryKeys = ["bookmarkId", "tagId"], foreignKeys = [
    ForeignKey(entity = PdfBookmarkEntity::class, parentColumns = ["id"], childColumns = ["bookmarkId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("tagId")])
data class BookmarkTagEntity(val bookmarkId: String, val tagId: String)

@Entity(tableName = "view_states", foreignKeys = [ForeignKey(entity = MediaEntity::class,
    parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE)])
data class ViewStateEntity(@PrimaryKey val mediaId: String, val watched: Boolean = false,
    val viewedMillis: Long = 0, val lastViewedAt: Long = 0, val modifiedAt: Long = 0,
    val pdfPage: Int = 0, val pdfOffset: Float = 0f, val pdfZoom: Float = 1f,
    val pdfPanX: Float = 0f, val pdfPanY: Float = 0f,
    val pdfPresentation: String? = null)

/** Catalog metadata only. Never indexes original PDF/media bytes. */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61, notIndexed = ["mediaId"])
@Entity(tableName = "media_search")
data class MediaSearchEntity(val mediaId: String, val body: String)

@Entity(tableName = "export_batches", indices = [Index("state")])
data class ExportBatchEntity(@PrimaryKey val id: String, val treeUri: String, val mode: String,
    val naming: String, val layout: String, val createdAt: Long, val state: String = "PAUSED",
    @ColumnInfo(defaultValue="'KEEP_BOTH'") val conflictPolicy: String = "KEEP_BOTH")

@Entity(tableName = "export_items", foreignKeys = [
    ForeignKey(entity = ExportBatchEntity::class, parentColumns = ["id"], childColumns = ["batchId"], onDelete = ForeignKey.CASCADE)
], indices = [Index(value = ["batchId", "ordinal"], unique = true), Index(value = ["batchId", "mediaId"], unique = true), Index("mediaId"), Index("state")])
data class ExportItemEntity(@PrimaryKey val id: String, val batchId: String, val mediaId: String,
    val ordinal: Int, val name: String, val state: String = "QUEUED", val destinationUri: String? = null,
    val verifiedSize: Long? = null, val verifiedSha256: String? = null, val copiedBytes: Long = 0,
    val errorCode: String? = null, val backupUri: String? = null)

@Entity(tableName = "viewed_intervals", primaryKeys = ["mediaId","startMs"], foreignKeys = [
    ForeignKey(entity = MediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE)
], indices = [Index(value = ["mediaId","endMs"])])
data class ViewedIntervalEntity(val mediaId: String,val startMs: Long,val endMs: Long)

@Fts4(tokenizer=FtsOptions.TOKENIZER_UNICODE61,notIndexed=["annotationId","kind"])
@Entity(tableName="annotation_search")
data class AnnotationSearchEntity(val annotationId: String,val kind: String,val body: String)

@Entity(tableName="collection_people",primaryKeys=["collectionId","personId"],foreignKeys=[
    ForeignKey(entity=CollectionEntity::class,parentColumns=["id"],childColumns=["collectionId"],onDelete=ForeignKey.CASCADE),
    ForeignKey(entity=PersonEntity::class,parentColumns=["id"],childColumns=["personId"],onDelete=ForeignKey.CASCADE)
],indices=[Index("personId")])
data class CollectionPersonEntity(val collectionId: String,val personId: String)
