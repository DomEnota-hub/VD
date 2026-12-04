package com.domenota.arcanum.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ImportMode { MOVE, COPY }
data class ImportSeriesPlan(val seriesId: String,val season: Int,val firstEpisode: Int)

/** Queue records contain source references, not source bytes or credentials. */
@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val createdAt: Long,
    val runState: String = "READY",
    val seriesId: String? = null,
    val season: Int? = null,
    val firstEpisode: Int? = null
)

@Entity(
    tableName = "import_items",
    foreignKeys = [ForeignKey(entity = ImportBatchEntity::class, parentColumns = ["id"],
        childColumns = ["batchId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["batchId", "ordinal"], unique = true), Index("state")]
)
data class ImportItemEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val ordinal: Int,
    val sourceUri: String,
    val originalName: String,
    val mimeType: String,
    val kind: String,
    val expectedSize: Long?,
    val state: String = "QUEUED",
    val verifiedSize: Long? = null,
    val verifiedSha256: String? = null,
    val errorCode: String? = null,
    val seriesIssue: String? = null
)
