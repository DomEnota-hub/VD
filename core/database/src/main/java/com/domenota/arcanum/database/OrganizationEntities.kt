package com.domenota.arcanum.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val id: String, val name: String,
    @ColumnInfo(defaultValue = "''") val normalizedName: String = "",
    @ColumnInfo(defaultValue = "'Folder'") val icon: String = "Folder",
    @ColumnInfo(defaultValue = "0") val sortOrder: Long = 0)

@Entity(tableName = "tags", indices = [Index(value = ["normalizedName"], unique = true)])
data class TagEntity(@PrimaryKey val id: String, val name: String, val normalizedName: String,
    val createdAt:Long?=System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val warning: Boolean = false)

@Entity(tableName = "media_tags", primaryKeys = ["mediaId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = MediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE)
    ], indices = [Index("tagId")])
data class MediaTagEntity(val mediaId: String, val tagId: String)
