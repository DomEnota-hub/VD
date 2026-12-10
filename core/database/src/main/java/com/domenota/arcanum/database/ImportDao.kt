package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * One sequential consumer. All methods are internal infrastructure, not authorization
 * or source-deletion APIs. Enqueue/resume must be guarded by the application access gate.
 * Stable item UUID is also the private storage basename, allowing retry without a second copy.
 */
@Dao
abstract class ImportDao {
    @Insert abstract suspend fun insertBatch(batch: ImportBatchEntity)
    @Insert abstract suspend fun insertItems(items: List<ImportItemEntity>)
    @Insert protected abstract suspend fun insertBatchLink(row:ImportBatchLinkEntity)
    @Query("SELECT url FROM import_batch_links WHERE batchId=:id") protected abstract suspend fun batchLink(id:String):String?
    @Query("INSERT OR IGNORE INTO material_source_links(mediaId,url) SELECT :mediaId,url FROM import_batch_links WHERE batchId=:batchId")
    protected abstract suspend fun attachSourceLink(mediaId:String,batchId:String)
    @Query("SELECT * FROM import_batches WHERE id = :id")
    abstract suspend fun batch(id: String): ImportBatchEntity?
    /** Bounded history, newest first; no automatic recovery of unselected batches. */
    @Query("""SELECT * FROM import_batches ORDER BY createdAt DESC, id DESC LIMIT :limit""")
    protected abstract fun queryRecentBatches(limit: Int): Flow<List<ImportBatchEntity>>

    fun observeRecentBatches(limit: Int = 30): Flow<List<ImportBatchEntity>> {
        require(limit in 1..200)
        return queryRecentBatches(limit)
    }

    // Manual expanding history; the bounded legacy API remains unchanged for existing callers.
    fun observeHistoryBatches(limit:Int):Flow<List<ImportBatchEntity>> {
        require(limit>0)
        return queryRecentBatches(limit)
    }

    @Query("""SELECT * FROM import_batches
        WHERE (:beforeTime IS NULL OR createdAt < :beforeTime
            OR (createdAt = :beforeTime AND id < :beforeId))
        ORDER BY createdAt DESC, id DESC LIMIT :limit""")
    protected abstract fun queryBatchPage(beforeTime: Long?, beforeId: String?,
                                          limit: Int): Flow<List<ImportBatchEntity>>

    fun observeBatchPage(before: ImportBatchEntity? = null, limit: Int = 30): Flow<List<ImportBatchEntity>> {
        require(limit in 1..200)
        return queryBatchPage(before?.createdAt, before?.id, limit)
    }

    @Query("SELECT * FROM import_items WHERE id = :id")
    abstract suspend fun item(id: String): ImportItemEntity?
    @Query("SELECT * FROM import_items WHERE batchId = :batchId ORDER BY ordinal")
    abstract suspend fun items(batchId: String): List<ImportItemEntity>
    @Query("SELECT COUNT(*) FROM import_items WHERE batchId = :batchId")
    abstract fun observeCount(batchId: String): Flow<Int>

    /** Next decision is independent of the currently displayed page. An existing
     * removal attempt must never be replayed. A verified denial may be skipped,
     * but REQUESTED/EXECUTING/UNKNOWN outcomes are not eligible. */
    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON b.id=i.batchId
        JOIN media m ON m.id=i.id
        WHERE b.id=:batchId AND b.mode='MOVE' AND b.runState='READY'
        AND i.state='SOURCE_RETAINED' AND i.errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND m.trashedAt IS NULL AND m.sha256=i.verifiedSha256 AND m.sizeBytes=i.verifiedSize
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId=i.id)
        ORDER BY i.ordinal LIMIT 1""")
    abstract suspend fun nextMoveConfirmation(batchId: String): ImportItemEntity?

    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON b.id=i.batchId JOIN media m ON m.id=i.id
        WHERE b.id=:batchId AND b.mode='MOVE' AND b.runState='READY'
        AND i.state='SOURCE_RETAINED' AND i.errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND i.sourceUri LIKE 'content://media/%' AND m.trashedAt IS NULL
        AND m.sha256=i.verifiedSha256 AND m.sizeBytes=i.verifiedSize
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId=i.id)
        ORDER BY i.ordinal LIMIT :limit""")
    abstract suspend fun mediaMoveCandidates(batchId: String, limit: Int): List<ImportItemEntity>

    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON b.id=i.batchId JOIN media m ON m.id=i.id
        WHERE b.id=:batchId AND b.mode='MOVE' AND b.runState='READY'
        AND i.state='SOURCE_RETAINED' AND i.errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND i.sourceUri LIKE 'content://%/document/%' AND m.trashedAt IS NULL
        AND m.sha256=i.verifiedSha256 AND m.sizeBytes=i.verifiedSize
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId=i.id)
        ORDER BY i.ordinal LIMIT :limit""")
    abstract suspend fun documentMoveCandidates(batchId:String,limit:Int):List<ImportItemEntity>

    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON b.id=i.batchId
        WHERE b.id=:batchId AND b.mode='MOVE' AND b.runState='READY'
        AND i.state='SOURCE_RETAINED' AND i.errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a
            WHERE a.itemId=i.id AND a.state!='RETAINED')
        ORDER BY i.ordinal LIMIT 1""")
    abstract suspend fun nextMoveRetainable(batchId: String): ImportItemEntity?

    /** Explicitly keep the original and proceed. Never report this as COMPLETED. */
    @Query("""UPDATE import_items SET errorCode='MOVE_SOURCE_SKIPPED'
        WHERE id=:id AND batchId=:batchId AND state='SOURCE_RETAINED'
        AND errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id=:batchId AND b.mode='MOVE' AND b.runState='READY')
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a
            WHERE a.itemId=:id AND a.state!='RETAINED')""")
    abstract suspend fun skipMoveRemoval(batchId: String,id: String): Int

    /** Aggregate in SQLite; never load a whole queue just to draw its progress. */
    @Query("""SELECT b.id AS batchId, b.mode, b.runState, COUNT(i.id) AS totalCount,
        COALESCE(SUM(CASE WHEN i.state = 'QUEUED' THEN 1 ELSE 0 END), 0) AS queuedCount,
        COALESCE(SUM(CASE WHEN i.state = 'COPYING' THEN 1 ELSE 0 END), 0) AS copyingCount,
        COALESCE(SUM(CASE WHEN i.state = 'VERIFIED' THEN 1 ELSE 0 END), 0) AS verifiedCount,
        COALESCE(SUM(CASE WHEN i.state = 'CATALOG_COMMITTED' THEN 1 ELSE 0 END), 0) AS committedCount,
        COALESCE(SUM(CASE WHEN i.state = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completedCount,
        COALESCE(SUM(CASE WHEN i.state = 'SOURCE_RETAINED' THEN 1 ELSE 0 END), 0) AS retainedCount,
        COALESCE(SUM(CASE WHEN i.state = 'FAILED' THEN 1 ELSE 0 END), 0) AS failedCount,
        COALESCE(SUM(CASE WHEN i.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING') THEN 1 ELSE 0 END), 0) AS duplicateCount,
        COALESCE(SUM(CASE WHEN i.state='SKIPPED' THEN 1 ELSE 0 END),0) AS skippedCount,
        COALESCE(SUM(CASE WHEN b.mode = 'MOVE' AND
            (i.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING') OR (i.state = 'SOURCE_RETAINED'
                AND COALESCE(i.errorCode, '') NOT IN ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED')))
            THEN 1 ELSE 0 END), 0) AS moveWaitingCount,
        COALESCE(SUM(i.expectedSize), 0) AS knownSourceBytes,
        COALESCE(SUM(CASE WHEN i.id IS NOT NULL AND i.expectedSize IS NULL THEN 1 ELSE 0 END), 0) AS unknownSizeCount,
        COALESCE(SUM(CASE WHEN i.state IN ('CATALOG_COMMITTED', 'COMPLETED', 'SOURCE_RETAINED')
            THEN i.verifiedSize ELSE 0 END), 0) AS publishedBytes
        FROM import_batches b LEFT JOIN import_items i ON i.batchId = b.id
        WHERE b.id = :batchId GROUP BY b.id""")
    abstract fun observeProgress(batchId: String): Flow<ImportBatchProgress?>

    @Query("""SELECT b.id AS batchId, b.mode, b.runState, COUNT(i.id) AS totalCount,
        COALESCE(SUM(CASE WHEN i.state = 'QUEUED' THEN 1 ELSE 0 END), 0) AS queuedCount,
        COALESCE(SUM(CASE WHEN i.state = 'COPYING' THEN 1 ELSE 0 END), 0) AS copyingCount,
        COALESCE(SUM(CASE WHEN i.state = 'VERIFIED' THEN 1 ELSE 0 END), 0) AS verifiedCount,
        COALESCE(SUM(CASE WHEN i.state = 'CATALOG_COMMITTED' THEN 1 ELSE 0 END), 0) AS committedCount,
        COALESCE(SUM(CASE WHEN i.state = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completedCount,
        COALESCE(SUM(CASE WHEN i.state = 'SOURCE_RETAINED' THEN 1 ELSE 0 END), 0) AS retainedCount,
        COALESCE(SUM(CASE WHEN i.state = 'FAILED' THEN 1 ELSE 0 END), 0) AS failedCount,
        COALESCE(SUM(CASE WHEN i.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING') THEN 1 ELSE 0 END), 0) AS duplicateCount,
        COALESCE(SUM(CASE WHEN i.state='SKIPPED' THEN 1 ELSE 0 END),0) AS skippedCount,
        COALESCE(SUM(CASE WHEN b.mode = 'MOVE' AND
            (i.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING') OR (i.state = 'SOURCE_RETAINED'
                AND COALESCE(i.errorCode, '') NOT IN ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED')))
            THEN 1 ELSE 0 END), 0) AS moveWaitingCount,
        COALESCE(SUM(i.expectedSize), 0) AS knownSourceBytes,
        COALESCE(SUM(CASE WHEN i.id IS NOT NULL AND i.expectedSize IS NULL THEN 1 ELSE 0 END), 0) AS unknownSizeCount,
        COALESCE(SUM(CASE WHEN i.state IN ('CATALOG_COMMITTED', 'COMPLETED', 'SOURCE_RETAINED')
            THEN i.verifiedSize ELSE 0 END), 0) AS publishedBytes
        FROM import_batches b LEFT JOIN import_items i ON i.batchId = b.id
        WHERE b.id IN (SELECT id FROM import_batches ORDER BY createdAt DESC,id DESC LIMIT :limit) GROUP BY b.id ORDER BY b.createdAt DESC,b.id DESC""")
    abstract fun observeRecentProgress(limit: Int): Flow<List<ImportBatchProgress>>

    @Query("SELECT * FROM import_items WHERE batchId=:batchId ORDER BY ordinal LIMIT :limit")
    abstract fun observeQueueItems(batchId: String, limit: Int): Flow<List<ImportItemEntity>>
    @Query("SELECT * FROM import_items WHERE batchId=:batchId AND state IN ('FAILED','SKIPPED') ORDER BY ordinal LIMIT :limit")
    abstract fun observeQueueIssues(batchId:String,limit:Int):Flow<List<ImportItemEntity>>

    @Query("""SELECT * FROM import_items WHERE batchId = :batchId AND ordinal > :afterOrdinal
        ORDER BY ordinal LIMIT :limit""")
    protected abstract suspend fun queryPage(batchId: String, afterOrdinal: Int, limit: Int): List<ImportItemEntity>

    /** Keyset pagination uses the existing unique (batchId, ordinal) index. */
    suspend fun pageItems(batchId: String, afterOrdinal: Int = -1, limit: Int = 100): List<ImportItemEntity> {
        require(afterOrdinal >= -1 && limit in 1..200)
        return queryPage(batchId, afterOrdinal, limit)
    }

    @Query("SELECT kind FROM collections WHERE id=:id")
    protected abstract suspend fun seriesKind(id: String): String?
    @Query("SELECT cycleLayout FROM collections WHERE id=:id AND kind='SERIES'")
    protected abstract suspend fun seriesLayout(id:String):String?
    @Query("""SELECT COUNT(*) FROM media_collections WHERE collectionId=:id AND season=:season
        AND episode BETWEEN :first AND :last AND (:except IS NULL OR mediaId!=:except)""")
    protected abstract suspend fun occupied(id: String,season: Int,first: Int,last: Int,except: String?): Int
    @Insert(onConflict=androidx.room.OnConflictStrategy.IGNORE)
    protected abstract suspend fun linkEpisode(row: MediaCollectionEntity): Long
    @Query("UPDATE import_items SET seriesIssue=:reason WHERE id=:id")
    protected abstract suspend fun seriesIssue(id: String,reason: String?): Int

    @Query("SELECT COUNT(*) FROM tags WHERE id=:id")
    protected abstract suspend fun assignmentTagExists(id:String):Int
    @Query("SELECT COUNT(*) FROM people WHERE id=:id")
    protected abstract suspend fun assignmentPersonExists(id:String):Int
    @Insert(onConflict=androidx.room.OnConflictStrategy.IGNORE)
    protected abstract suspend fun linkImportedTag(row:MediaTagEntity):Long
    @Insert(onConflict=androidx.room.OnConflictStrategy.IGNORE)
    protected abstract suspend fun linkImportedPerson(row:MediaPersonEntity):Long

    private suspend fun validateAssignments(assignment:ImportAssignments,hasPdf:Boolean) {
        assignment.validate()
        require(!hasPdf || (assignment.personIds.isEmpty() && assignment.collectionId==null))
        for(id in assignment.tagIds)check(assignmentTagExists(id)==1){"IMPORT_ASSIGNMENT_UNAVAILABLE"}
        for(id in assignment.personIds)check(assignmentPersonExists(id)==1){"IMPORT_ASSIGNMENT_UNAVAILABLE"}
        assignment.collectionId?.let{check(seriesKind(it)=="PLAIN"){"IMPORT_ASSIGNMENT_UNAVAILABLE"}}
    }

    private suspend fun attachAssignments(row:ImportItemEntity,parent:ImportBatchEntity) {
        val assignment=parent.assignments()
        if(assignment.isEmpty())return
        // Inside the same Room transaction as media publication. Missing targets
        // fail closed: source removal must not begin on a failed catalog commit.
        validateAssignments(assignment,row.kind=="PDF")
        for(id in assignment.tagIds)linkImportedTag(MediaTagEntity(row.id,id))
        for(id in assignment.personIds)linkImportedPerson(MediaPersonEntity(row.id,id))
        assignment.collectionId?.let{linkEpisode(MediaCollectionEntity(row.id,it))}
    }

    private suspend fun attachEpisode(row: ImportItemEntity,parent: ImportBatchEntity) {
        val series=parent.seriesId ?: return
        val season=requireNotNull(parent.season)
        val episode=Math.addExact(requireNotNull(parent.firstEpisode),row.ordinal)
        val reason=when {
            seriesKind(series)!="SERIES" || (seriesLayout(series)=="SEQUENCE" && season!=0) -> "SERIES_UNAVAILABLE"
            occupied(series,season,episode,episode,row.id)>0 -> "EPISODE_CONFLICT"
            linkEpisode(MediaCollectionEntity(row.id,series,row.ordinal.toLong(),season,episode)) == -1L -> "EPISODE_LINK_EXISTS"
            else -> null
        }
        check(seriesIssue(row.id,reason)==1)
    }

    @Transaction
    open suspend fun enqueue(batch: ImportBatchEntity, items: List<ImportItemEntity>) {
        require(batch.id.isNotBlank() && batch.runState == "READY")
        require(batch.mode in ImportMode.entries.map { it.name })
        require(items.isNotEmpty())
        require(items.all { it.batchId == batch.id && it.ordinal >= 0 &&
            ID.matches(it.id) && it.sourceUri.startsWith("content://") &&
            it.originalName.isNotBlank() && it.kind in setOf("IMAGE", "VIDEO", "PDF") &&
            (it.expectedSize == null || it.expectedSize >= 0L) &&
            it.state == "QUEUED" && it.verifiedSize == null &&
            it.verifiedSha256 == null && it.errorCode == null })
        require(items.map { it.sourceUri }.distinct().size == items.size)
        require(items.all {it.seriesIssue==null})
        validateAssignments(batch.assignments(),items.any{it.kind=="PDF"})
        val series=batch.seriesId
        if(series!=null) {
            val season=requireNotNull(batch.season);val start=requireNotNull(batch.firstEpisode)
            require(season>=0 && start>=0 && items.size<=500 && items.all {it.kind=="VIDEO"})
            val last=Math.addExact(start,items.maxOf {it.ordinal})
            check(seriesKind(series)=="SERIES" && (seriesLayout(series)!="SEQUENCE" || season==0) &&
                occupied(series,season,start,last,null)==0) {"EPISODE_CONFLICT"}
        } else require(batch.season==null && batch.firstEpisode==null)
        insertBatch(batch)
        insertItems(items)
    }

    /** Link is persisted atomically with the confirmed batch, including replay. */
    @Transaction
    open suspend fun enqueueOnceWithLink(request:ImportBatchEntity,items:List<ImportItemEntity>,sourceLink:String?){
        val clean=sourceLink?.takeIf{it.isNotBlank()}?.let{requireNotNull(validMaterialSourceUrl(it))}
        if(batch(request.id)!=null){
            check(batchLink(request.id)==clean){"Confirmed link changed; existing batch retained"}
            enqueueOnce(request,items)
        }else{
            enqueueOnce(request,items)
            if(clean!=null)insertBatchLink(ImportBatchLinkEntity(request.id,clean))
        }
    }

    /**
     * A confirmed, memory-scoped request has a stable batch ID and stable item IDs.
     * If cancellation races a successful commit, replay of the same selection
     * returns the original batch without rewinding or duplicating any rows.
     * Reject a changed selection or mode. No source or worker side effects.
     */
    @Transaction
    open suspend fun enqueueOnce(request: ImportBatchEntity, requestedItems: List<ImportItemEntity>) {
        val existing = batch(request.id)
        if (existing == null) {
            enqueue(request, requestedItems)
            return
        }
        check(existing.mode == request.mode && existing.seriesId==request.seriesId &&
            existing.season==request.season && existing.firstEpisode==request.firstEpisode && existing.assignments()==request.assignments() && requestedItems.isNotEmpty())
        val saved = items(request.id)
        check(saved.size == requestedItems.size)
        check(saved.zip(requestedItems).all { (old, requested) ->
            old.copy(state = "QUEUED", verifiedSize = null, verifiedSha256 = null, errorCode = null,seriesIssue=null) == requested
        }) { "Confirmed selection changed; existing batch retained" }
    }

    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON i.batchId = b.id
        WHERE i.state = 'QUEUED' AND b.runState = 'READY'
        AND (:batchId IS NULL OR b.id = :batchId)
        AND (b.mode != 'MOVE' OR NOT EXISTS (
            SELECT 1 FROM import_items waiting WHERE waiting.batchId = b.id
            AND ((waiting.state = 'CATALOG_COMMITTED' OR (:batchCopy = 0 AND waiting.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING')))
                OR (:batchCopy = 0 AND waiting.state = 'SOURCE_RETAINED'
                    AND COALESCE(waiting.errorCode, '') NOT IN ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED')))))
        AND NOT EXISTS (SELECT 1 FROM import_items busy WHERE busy.state IN ('COPYING', 'VERIFIED')
            AND (:batchId IS NULL OR busy.batchId = :batchId))
        ORDER BY b.createdAt, b.id, i.ordinal LIMIT 1""")
    abstract suspend fun nextQueued(batchId: String? = null, batchCopy: Boolean = false): ImportItemEntity?

    /** Same backpressure at the atomic claim boundary, not just in the selection query. */
    @Query("""UPDATE import_items SET state = 'COPYING', errorCode = NULL
        WHERE id = :id AND state = 'QUEUED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id = import_items.batchId
            AND b.runState = 'READY' AND (b.mode != 'MOVE' OR NOT EXISTS (
                SELECT 1 FROM import_items waiting WHERE waiting.batchId = b.id
                AND ((waiting.state IN ('COPYING', 'VERIFIED', 'CATALOG_COMMITTED') OR (:batchCopy = 0 AND waiting.state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING')))
                    OR (:batchCopy = 0 AND waiting.state = 'SOURCE_RETAINED'
                        AND COALESCE(waiting.errorCode, '') NOT IN ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED'))))))""")
    abstract suspend fun claim(id: String, batchCopy: Boolean = false): Int

    @Transaction
    open suspend fun claimNext(batchId: String? = null, batchCopy: Boolean = false): ImportItemEntity? {
        val next = nextQueued(batchId,batchCopy) ?: return null
        return if (claim(next.id,batchCopy) == 1) next.copy(state = "COPYING") else null
    }

    @Query("""UPDATE import_items SET state = 'VERIFIED', verifiedSize = :size, verifiedSha256 = :sha
        WHERE id = :id AND state = 'COPYING' AND (expectedSize IS NULL OR expectedSize = :size)""")
    abstract suspend fun saveVerification(id: String, size: Long, sha: String): Int

    @Transaction
    open suspend fun markVerified(id: String, size: Long, sha: String) {
        require(size >= 0 && SHA.matches(sha))
        check(saveVerification(id, size, sha) == 1) { "Import is not in the expected copying state" }
    }

    @Query("SELECT * FROM media WHERE id = :id")
    abstract suspend fun findMedia(id: String): MediaEntity?
    @Insert abstract suspend fun insertMedia(media: MediaEntity)
    @Query("UPDATE import_items SET state = 'CATALOG_COMMITTED' WHERE id = :id AND state = 'VERIFIED'")
    abstract suspend fun markCatalogCommitted(id: String): Int

    /**
     * The caller must first verify the actual owned file. Room atomically publishes
     * the media row and its queue checkpoint. A duplicate ID with different data
     * must fail rather than overwrite existing media. Never deletes a source.
     */
    @Transaction
    open suspend fun commitVerified(id: String, addedAt: Long) {
        val row = requireNotNull(item(id))
        check(row.state == "VERIFIED")
        val size = requireNotNull(row.verifiedSize)
        val sha = requireNotNull(row.verifiedSha256)
        require(size >= 0 && SHA.matches(sha))
        require(row.expectedSize == null || row.expectedSize == size)
        val candidate = MediaEntity(row.id, row.kind, "${row.id}.bin",
            row.originalName, row.originalName, row.mimeType, size, addedAt, sha256 = sha)
        val previous = findMedia(id)
        if (previous == null) insertMedia(candidate)
        else check(previous.storageName == candidate.storageName && previous.kind == row.kind &&
            previous.sizeBytes == size && previous.sha256 == sha && previous.trashedAt == null) {
            "Catalog ID conflict"
        }
        val parent=requireNotNull(batch(row.batchId))
        attachAssignments(row,parent)
        attachSourceLink(row.id,parent.id)
        attachEpisode(row,parent)
        check(markCatalogCommitted(id) == 1)
    }

    @Query("""UPDATE import_items SET state = 'COMPLETED'
        WHERE id = :id AND state = 'CATALOG_COMMITTED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id = import_items.batchId AND b.mode = 'COPY')""")
    abstract suspend fun finishCopy(id: String): Int

    // A move may finish with its source retained, but this must not be reported as a successful move.
    @Query("""UPDATE import_items SET state = 'SOURCE_RETAINED', errorCode = :reason
        WHERE id = :id AND state = 'CATALOG_COMMITTED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id = import_items.batchId AND b.mode = 'MOVE')""")
    abstract suspend fun retainMoveSource(id: String, reason: String): Int

    @Query("""UPDATE import_items SET state = 'FAILED', errorCode = :reason
        WHERE id = :id AND state IN ('COPYING', 'VERIFIED')""")
    abstract suspend fun failBeforeCommit(id: String, reason: String): Int

    /** Stop the batch atomically with its low-space failure; leave other items queued. */
    @Transaction
    open suspend fun failForLowSpaceAndPause(id: String) {
        val row = requireNotNull(item(id))
        val failed = failBeforeCommit(id, "LOW_SPACE") == 1 || flagCommittedError(id, "LOW_SPACE") == 1
        check(failed) { "Unexpected low-space checkpoint" }
        pauseBatch(row.batchId)
        check(batch(row.batchId)?.runState == "PAUSED")
    }

    /** Retry only a chosen failure from this batch. No URI guessing or replacement. */
    @Transaction
    open suspend fun retrySelectedFailure(batchId: String, itemId: String): Boolean {
        val row = item(itemId) ?: return false
        if (row.batchId != batchId) return false
        return when (row.state) {
            "FAILED" -> retryFailed(itemId) == 1
            "CATALOG_COMMITTED" -> retryCommittedVerification(itemId) == 1
            else -> false
        }
    }

    @Query("""UPDATE import_items SET state='SKIPPED',errorCode='BATCH_CANCELLED'
        WHERE batchId=:batch AND state='QUEUED' AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id=:batch AND b.runState='PAUSED')""")
    abstract suspend fun cancelQueued(batch: String): Int

    @Query("""UPDATE import_items SET state='DUPLICATE_SKIPPING'
        WHERE id=:id AND state='DUPLICATE_PENDING' AND errorCode IN ('DUPLICATE_ACTIVE','DUPLICATE_IN_TRASH')
        AND NOT EXISTS (SELECT 1 FROM media m WHERE m.id=:id)
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id=import_items.batchId AND b.runState='READY')""")
    abstract suspend fun beginDuplicateSkip(id: String): Int

    @Query("""UPDATE import_items SET state='SKIPPED',errorCode=CASE errorCode WHEN 'DUPLICATE_ACTIVE' THEN 'DUPLICATE_SKIPPED_ACTIVE' WHEN 'DUPLICATE_IN_TRASH' THEN 'DUPLICATE_SKIPPED_IN_TRASH' ELSE 'DUPLICATE_SKIPPED' END
        WHERE id=:id AND state='DUPLICATE_SKIPPING' AND NOT EXISTS (SELECT 1 FROM media m WHERE m.id=:id)""")
    abstract suspend fun finishDuplicateSkip(id: String): Int

    @Query("UPDATE import_batches SET runState = 'PAUSED' WHERE id = :id AND runState = 'READY'")
    abstract suspend fun pauseBatch(id: String): Int
    @Query("UPDATE import_batches SET runState = 'READY' WHERE id = :id AND runState = 'PAUSED'")
    abstract suspend fun resumeBatch(id: String): Int

    @Query("""UPDATE import_items SET state = 'QUEUED', verifiedSize = NULL, verifiedSha256 = NULL, errorCode = NULL
        WHERE id = :id AND state = 'FAILED'""")
    abstract suspend fun retryFailed(id: String): Int

    /**
     * Only call when the sole consumer has stopped / at process recovery.
     * Reverify the owned file against the source before committing.
     * Never rewind CATALOG_COMMITTED or terminal rows, never replay a deletion.
     */
    @Query("""UPDATE import_items SET state = 'QUEUED', verifiedSize = NULL, verifiedSha256 = NULL
        WHERE state IN ('COPYING', 'VERIFIED') AND (:batchId IS NULL OR batchId = :batchId)""")
    abstract suspend fun recoverInterruptedCopies(batchId: String? = null): Int

    @Query("""SELECT i.* FROM import_items i JOIN import_batches b ON i.batchId = b.id
        WHERE i.state = 'CATALOG_COMMITTED' AND i.errorCode IS NULL AND b.runState = 'READY'
        AND (:batchId IS NULL OR b.id = :batchId)
        ORDER BY b.createdAt, b.id, i.ordinal LIMIT 1""")
    abstract suspend fun nextCommitted(batchId: String? = null): ImportItemEntity?

    @Query("""UPDATE import_items SET state = 'QUEUED', verifiedSize = NULL, verifiedSha256 = NULL, errorCode = NULL
        WHERE id = :id AND state IN ('COPYING', 'VERIFIED')""")
    abstract suspend fun requeueInterrupted(id: String): Int

    @Query("""UPDATE import_items SET errorCode = :reason
        WHERE id = :id AND state = 'CATALOG_COMMITTED'""")
    abstract suspend fun flagCommittedError(id: String, reason: String): Int

    @Query("""UPDATE import_items SET errorCode = NULL
        WHERE id = :id AND state = 'CATALOG_COMMITTED' AND errorCode IS NOT NULL""")
    abstract suspend fun retryCommittedVerification(id: String): Int

    /** Indexed lookup, bounded to one candidate at a time; includes the trash. */
    @Query("""SELECT * FROM media WHERE sha256 = :sha AND sizeBytes = :size AND id != :excludeId
        AND (:afterId IS NULL OR id > :afterId) ORDER BY id LIMIT 1""")
    abstract suspend fun nextDuplicateCandidate(sha: String, size: Long, excludeId: String,
                                               afterId: String?): MediaEntity?

    @Query("""UPDATE import_items SET state = 'DUPLICATE_PENDING', errorCode = :reason
        WHERE id = :id AND state = 'VERIFIED'""")
    abstract suspend fun markDuplicatePending(id: String, reason: String): Int

    @Query("""SELECT * FROM import_items WHERE batchId = :batchId AND state = 'DUPLICATE_PENDING'
        ORDER BY ordinal LIMIT :limit OFFSET :offset""")
    abstract suspend fun pendingDuplicates(batchId: String, limit: Int, offset: Int): List<ImportItemEntity>

    @Query("""SELECT * FROM import_items WHERE batchId=:batchId AND state IN ('DUPLICATE_PENDING','DUPLICATE_SKIPPING')
        ORDER BY ordinal LIMIT :limit""")
    abstract suspend fun duplicateWork(batchId:String,limit:Int):List<ImportItemEntity>

    /** Only the explicitly selected, unchanged pending row may be published. */
    @Query("""UPDATE import_items SET state = :terminalState, errorCode = :reason
        WHERE id = :id AND state = 'DUPLICATE_PENDING'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id = import_items.batchId
            AND b.runState = 'READY' AND b.mode = :mode)""")
    protected abstract suspend fun finishKeepBoth(id: String, mode: String,
        terminalState: String, reason: String?): Int

    /**
     * Persistence only. Caller must hold the shared file-operation lock, verify
     * the actual owned incoming bytes and have an explicit KEEP_BOTH decision.
     * A stale conflict snapshot is rejected. Existing material, links, source
     * and both physical copies are never changed by this transaction.
     * No additional migration is needed. No automatic decision or deletion.
     */
    @Transaction
    open suspend fun commitKeepBoth(expected: ImportItemEntity, addedAt: Long, moveEligible:Boolean=false) {
        require(expected.state == "DUPLICATE_PENDING" && ID.matches(expected.id) && addedAt >= 0)
        check(item(expected.id) == expected) { "Conflict changed; review again" }
        val parent = requireNotNull(batch(expected.batchId))
        check(parent.runState == "READY")
        val mode = ImportMode.valueOf(parent.mode)
        check(expected.errorCode in setOf("DUPLICATE_ACTIVE", "DUPLICATE_IN_TRASH", "DUPLICATE_UNVERIFIED"))
        val size = requireNotNull(expected.verifiedSize)
        val sha = requireNotNull(expected.verifiedSha256)
        require(size >= 0 && SHA.matches(sha) &&
            (expected.expectedSize == null || expected.expectedSize == size))
        check(findMedia(expected.id) == null) { "Incoming catalog ID already exists" }
        insertMedia(MediaEntity(expected.id, expected.kind, "${expected.id}.bin",
            expected.originalName, expected.originalName, expected.mimeType, size, addedAt,
            sha256 = sha))
        attachSourceLink(expected.id,parent.id)
        attachEpisode(expected,parent)
        val terminal = if (mode == ImportMode.COPY) "COMPLETED" else "SOURCE_RETAINED"
        // Keep this distinct from ordinary MOVE. A conflict resolution must not
        // implicitly qualify for the future source-removal journal.
        val reason = if (mode == ImportMode.MOVE) {
            if(moveEligible) "SOURCE_DELETE_NOT_ENABLED" else "DUPLICATE_KEEP_BOTH_SOURCE_RETAINED"
        } else null
        check(finishKeepBoth(expected.id, parent.mode, terminal, reason) == 1)
    }

    private companion object {
        val ID = Regex("[A-Za-z0-9_-]{1,100}")
        val SHA = Regex("[0-9a-f]{64}")
    }
}
