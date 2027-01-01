package com.domenota.arcanum.database

import android.net.Uri
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

/**
 * Persistence boundary ONLY. Never reads or deletes external/private files.
 * Callers will need a live authorization and serialized file/provider operations.
 * Matching rows and caller-supplied fingerprints do not prove current permissions,
 * provider identity or actual bytes. Do not wire this DAO to deletion until those
 * checks, reconciliation and native QA are implemented.
 */
@Dao
abstract class SourceRemovalDao {
    @Query("SELECT * FROM source_removal_attempts WHERE id = :id")
    abstract suspend fun attempt(id: String): SourceRemovalAttemptEntity?

    @Query("SELECT * FROM source_removal_attempts WHERE itemId = :itemId")
    abstract suspend fun forItem(itemId: String): SourceRemovalAttemptEntity?

    @Query("SELECT * FROM import_items WHERE id = :id")
    protected abstract suspend fun importItem(id: String): ImportItemEntity?

    @Query("SELECT * FROM import_batches WHERE id = :id")
    protected abstract suspend fun importBatch(id: String): ImportBatchEntity?

    @Query("SELECT * FROM media WHERE id = :id")
    protected abstract suspend fun media(id: String): MediaEntity?

    @Insert
    protected abstract suspend fun insertAttempt(attempt: SourceRemovalAttemptEntity)

    /**
     * Record a single intent against a verified, committed MOVE whose source
     * is still retained. No COPY, duplicate, paused batch, trashed media or
     * existing attempt can enter this boundary. Transaction alone never deletes.
     */
    @Transaction
    open suspend fun recordIntent(id: String, itemId: String, proof: SourceRemovalProof, now: Long) {
        require(ID.matches(id) && ID.matches(itemId) && now >= 0L)
        require(proof.sourceIdentity.isNotBlank() && proof.sourceIdentity.length <= 2048)
        val uri = Uri.parse(proof.sourceUri)
        require(uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
            !uri.path.isNullOrBlank() && uri.fragment == null)
        if (proof.route == SourceRemovalRoute.MEDIASTORE) require(uri.authority == "media")
        require(proof.sourceSize >= 0L && proof.sourceSize == proof.privateSize &&
            SHA.matches(proof.sourceSha256) && proof.sourceSha256 == proof.privateSha256)
        val item = requireNotNull(importItem(itemId))
        val batch = requireNotNull(importBatch(item.batchId))
        check(batch.mode == ImportMode.MOVE.name && batch.runState == "READY")
        check(item.state == "SOURCE_RETAINED" && item.errorCode == "SOURCE_DELETE_NOT_ENABLED")
        check(item.sourceUri == proof.sourceUri && item.verifiedSize == proof.sourceSize &&
            item.verifiedSha256 == proof.sourceSha256 &&
            (item.expectedSize == null || item.expectedSize == proof.sourceSize))
        val catalog = requireNotNull(media(itemId))
        check(catalog.trashedAt == null && catalog.storageName == "${itemId}.bin" &&
            catalog.storageName == proof.privateStorageName && catalog.kind == item.kind &&
            catalog.sizeBytes == proof.privateSize && catalog.sha256 == proof.privateSha256)
        check(forItem(itemId) == null) { "A removal attempt already exists; reconciliation required" }
        insertAttempt(SourceRemovalAttemptEntity(id, itemId, proof.sourceUri, proof.sourceIdentity,
            proof.route.name, catalog.storageName, proof.privateSize, proof.privateSha256, now))
    }

    @Query("UPDATE source_removal_attempts SET state='EXECUTING' WHERE id=:id AND state='REQUESTED'")
    abstract suspend fun markExecuting(id: String): Int

    @Query("""UPDATE source_removal_attempts SET state = :state, outcome = :outcome, finishedAt = :now
        WHERE id = :id AND state IN ('REQUESTED','EXECUTING') AND createdAt <= :now""")
    protected abstract suspend fun saveOutcome(id: String, state: String, outcome: String, now: Long): Int

    /**
     * Only the live, serialized coordinator may report observed provider results.
     * Terminal results are immutable. UNKNOWN is not a successful deletion.
     * No queue status or media row is changed until a future reconciliation design.
     */
    suspend fun recordOutcome(id: String, outcome: SourceRemovalOutcome, now: Long): Boolean {
        require(now >= 0)
        val state = when (outcome) {
            SourceRemovalOutcome.REMOVED_VERIFIED -> "REMOVED"
            SourceRemovalOutcome.RETAINED_VERIFIED, SourceRemovalOutcome.USER_DENIED -> "RETAINED"
            SourceRemovalOutcome.INDETERMINATE -> "UNKNOWN"
        }
        return saveOutcome(id, state, outcome.name, now) == 1
    }

    @Query("""UPDATE import_items SET state = 'COMPLETED', errorCode = NULL
        WHERE id = :itemId AND state = 'SOURCE_RETAINED' AND errorCode = 'SOURCE_DELETE_NOT_ENABLED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id = import_items.batchId AND b.mode = 'MOVE')""")
    protected abstract suspend fun markMoveComplete(itemId: String): Int

    /**
     * Atomically record terminal evidence and, only for a verified provider
     * result, complete MOVE. Caller must independently recheck private bytes,
     * correlate the real result and hold the shared operation lock.
     * Remains disconnected until provider/device acceptance.
     */
    @Transaction
    open suspend fun finishMoveAttempt(id: String, outcome: SourceRemovalOutcome, now: Long): Boolean {
        require(now >= 0L)
        val a = attempt(id) ?: return false
        if (a.state !in setOf("REQUESTED", "EXECUTING")) return false
        if (outcome == SourceRemovalOutcome.REMOVED_VERIFIED) {
            val row = requireNotNull(importItem(a.itemId))
            val current = requireNotNull(media(a.itemId))
            check(row.state == "SOURCE_RETAINED" && row.errorCode == "SOURCE_DELETE_NOT_ENABLED" &&
                row.sourceUri == a.sourceUri && row.verifiedSize == a.verifiedSize &&
                row.verifiedSha256 == a.verifiedSha256)
            check(current.trashedAt == null && current.storageName == a.storageName &&
                current.sizeBytes == a.verifiedSize && current.sha256 == a.verifiedSha256)
        }
        if (!recordOutcome(id, outcome, maxOf(now, a.createdAt))) return false
        if (outcome == SourceRemovalOutcome.REMOVED_VERIFIED)
            check(markMoveComplete(a.itemId) == 1) { "MOVE checkpoint conflict" }
        return true
    }

    /** Only IDs owned by a live createWriteRequest run; these requests cannot themselves remove sources.
     * Executing/terminal rows are deliberately ineligible for reuse. */
    @Query("DELETE FROM source_removal_attempts WHERE id IN (:ids) AND route='MEDIASTORE' AND state='REQUESTED'")
    abstract suspend fun releaseUnusedWriteRequests(ids: List<String>): Int

    /**
     * Call ONLY after proving the previous consumer and any associated system
     * request are no longer owned by a live run. An interrupted intent is UNKNOWN,
     * not eligible for replay. A late outcome cannot overwrite this state.
     */
    @Query("""UPDATE source_removal_attempts SET state = 'UNKNOWN', outcome = 'INDETERMINATE',
        finishedAt = CASE WHEN createdAt > :now THEN createdAt ELSE :now END
        WHERE state IN ('REQUESTED','EXECUTING')
          AND (:batch IS NULL OR itemId IN (SELECT id FROM import_items WHERE batchId = :batch))""")
    protected abstract suspend fun markInterruptedUnknown(now: Long, batch: String?): Int

    suspend fun recoverInterrupted(now: Long, batch: String? = null): Int {
        require(now >= 0)
        return markInterruptedUnknown(now, batch)
    }

    private companion object {
        val ID = Regex("[A-Za-z0-9_-]{1,100}")
        val SHA = Regex("[0-9a-f]{64}")
    }
}
