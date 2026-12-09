package com.domenota.arcanum.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "media",
    foreignKeys = [ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"],
        childColumns = ["categoryId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("categoryId"), Index(value = ["trashedAt", "addedAt", "id"]), Index("sha256")])
data class MediaEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val storageName: String,
    val title: String,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val categoryId: String? = null,
    val description: String = "",
    val sha256: String? = null,
    val createdAt: Long? = null,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val pageCount: Int? = null,
    val favorite: Boolean = false,
    val trashedAt: Long? = null,
    val positionMs: Long = 0L,
    val coverTimeMs:Long?=null,
    @androidx.room.ColumnInfo(defaultValue="0") val coverRevision:Long=0L,
    val previewPlan:String?=null,
    val pdfCoverSpec:String?=null,
    @androidx.room.ColumnInfo(defaultValue="0") val continueHidden:Boolean=false
)
