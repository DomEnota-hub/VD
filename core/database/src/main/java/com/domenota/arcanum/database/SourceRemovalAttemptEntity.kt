package com.domenota.arcanum.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Only these routes may be considered later. A read-only Share URI is not a deletion route. */
enum class SourceRemovalRoute { MEDIASTORE, DOCUMENT }

enum class SourceRemovalOutcome { REMOVED_VERIFIED, RETAINED_VERIFIED, USER_DENIED, INDETERMINATE }

/**
 * Evidence supplied by a future authorized coordinator after fresh, independent
 * byte verification. This value does NOT itself grant access to any provider.
 */
data class SourceRemovalProof(
    val sourceUri: String,
    val sourceIdentity: String,
    val route: SourceRemovalRoute,
    val sourceSize: Long,
    val sourceSha256: String,
    val privateStorageName: String,
    val privateSize: Long,
    val privateSha256: String
)

/**
 * Durable intent is recorded BEFORE any side effect. A unique itemId deliberately
 * prohibits automatic retries, even after an uncertain or denied result.
 * A later, explicit reconciliation/retry design must not erase the old evidence.
 */
@Entity(tableName = "source_removal_attempts",
    foreignKeys = [ForeignKey(entity = ImportItemEntity::class, parentColumns = ["id"],
        childColumns = ["itemId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["itemId"], unique = true), Index("state")])
data class SourceRemovalAttemptEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val sourceUri: String,
    val sourceIdentity: String,
    val route: String,
    val storageName: String,
    val verifiedSize: Long,
    val verifiedSha256: String,
    val createdAt: Long,
    val state: String = "REQUESTED",
    val outcome: String? = null,
    val finishedAt: Long? = null
)
