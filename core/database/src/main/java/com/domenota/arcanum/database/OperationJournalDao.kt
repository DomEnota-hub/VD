package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class OperationJournalRow(val kind: String,val id: String,val batchId: String?,val name: String,
    val startedAt: Long,val state: String,val error: String?,val bytes: Long,val unfinished: Boolean)

@Dao
abstract class OperationJournalDao {
    /** Actual durable state, not an independent log that can claim a false completion.
     * Terminal evidence remains in the underlying tables even when hidden from history. */
    @Query("""SELECT * FROM (
        SELECT 'IMPORT' AS kind,i.id AS id,i.batchId AS batchId,i.originalName AS name,
            b.createdAt AS startedAt,i.state AS state,COALESCE(i.seriesIssue,i.errorCode) AS error,
            COALESCE(i.verifiedSize,i.expectedSize,0) AS bytes,
            CASE WHEN i.state IN ('COMPLETED','SKIPPED') OR (i.state='SOURCE_RETAINED' AND
                i.errorCode IN ('MOVE_SOURCE_SKIPPED','DUPLICATE_KEEP_BOTH_SOURCE_RETAINED')) THEN 0 ELSE 1 END AS unfinished
        FROM import_items i JOIN import_batches b ON i.batchId=b.id
        UNION ALL
        SELECT 'EXPORT',i.id,i.batchId,i.name,b.createdAt,i.state,i.errorCode,i.copiedBytes,
            CASE WHEN i.state IN ('COPIED','MOVED','SKIPPED') OR b.state='CANCELLED' THEN 0 ELSE 1 END
        FROM export_items i JOIN export_batches b ON i.batchId=b.id
        UNION ALL
        SELECT 'REMOVAL',r.mediaId,NULL,COALESCE(m.title,r.storageName),r.createdAt,r.state,NULL,r.sizeBytes,
            CASE WHEN r.state='DONE' THEN 0 ELSE 1 END
        FROM private_removals r LEFT JOIN media m ON m.id=r.mediaId WHERE r.purpose='PURGE'
        ) history
        WHERE (unfinished=1 OR startedAt>=:since) AND (:kind='ALL' OR kind=:kind)
        AND (:errors=0 OR error IS NOT NULL OR state IN ('FAILED','REVIEW_REQUIRED','UNKNOWN','PENDING'))
        ORDER BY startedAt DESC,kind,id LIMIT :limit OFFSET :offset""")
    abstract fun observe(since: Long,kind: String,errors: Boolean,limit: Int=50,offset: Int=0): Flow<List<OperationJournalRow>>

    /** Aggregate the full party before filtering; keep per-item observe() for detailed evidence. */
    @Query("""WITH history AS (
        SELECT 'IMPORT' AS kind,i.id AS id,i.batchId AS batchId,i.originalName AS name,
            b.createdAt AS startedAt,i.state AS state,COALESCE(i.seriesIssue,i.errorCode) AS error,
            COALESCE(i.verifiedSize,i.expectedSize,0) AS bytes,
            CASE WHEN i.state IN ('COMPLETED','SKIPPED') OR (i.state='SOURCE_RETAINED' AND
                i.errorCode IN ('MOVE_SOURCE_SKIPPED','DUPLICATE_KEEP_BOTH_SOURCE_RETAINED')) THEN 0 ELSE 1 END AS unfinished
        FROM import_items i JOIN import_batches b ON i.batchId=b.id
        UNION ALL
        SELECT 'EXPORT',i.id,i.batchId,i.name,b.createdAt,i.state,i.errorCode,i.copiedBytes,
            CASE WHEN i.state IN ('COPIED','MOVED','SKIPPED') OR b.state='CANCELLED' THEN 0 ELSE 1 END
        FROM export_items i JOIN export_batches b ON i.batchId=b.id
        UNION ALL
        SELECT 'REMOVAL',r.mediaId,NULL,COALESCE(m.title,r.storageName),r.createdAt,r.state,NULL,r.sizeBytes,
            CASE WHEN r.state='DONE' THEN 0 ELSE 1 END
        FROM private_removals r LEFT JOIN media m ON m.id=r.mediaId WHERE r.purpose='PURGE'

    ), grouped AS (
        SELECT kind,COALESCE(batchId,id) AS id,batchId,
            CASE WHEN batchId IS NULL THEN MAX(name)
                 ELSE CAST(SUM(CASE WHEN unfinished=0 THEN 1 ELSE 0 END) AS TEXT)
                     || ' / ' || CAST(COUNT(*) AS TEXT) || ' файлов' END AS name,
            MIN(startedAt) AS startedAt,
            CASE WHEN batchId IS NULL THEN MAX(state)
                 WHEN MAX(CASE WHEN state IN ('FAILED','UNKNOWN','REVIEW_REQUIRED') OR
                      (error IS NOT NULL AND error NOT IN ('DUPLICATE_SKIPPED','NAME_CONFLICT_SKIPPED','MOVE_SOURCE_SKIPPED','DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','SOURCE_DELETE_NOT_ENABLED','PRIVATE_SOURCE_REMOVAL_PENDING')) THEN 1 ELSE 0 END)=1 THEN 'REVIEW_REQUIRED'
                 WHEN MAX(CASE WHEN state IN ('COPYING','RESERVED','VERIFIED','CATALOG_COMMITTED','CREATING','PUBLISHING') THEN 1 ELSE 0 END)=1 AND MAX(unfinished)=1 THEN 'COPYING'
                 WHEN MAX(unfinished)=1 THEN 'PENDING'
                 ELSE 'COMPLETED' END AS state,
            MAX(CASE WHEN error NOT IN ('DUPLICATE_SKIPPED','NAME_CONFLICT_SKIPPED','MOVE_SOURCE_SKIPPED','DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','SOURCE_DELETE_NOT_ENABLED','PRIVATE_SOURCE_REMOVAL_PENDING') THEN error ELSE NULL END) AS error,
            COALESCE(SUM(bytes),0) AS bytes,MAX(unfinished) AS unfinished
        FROM history GROUP BY kind,COALESCE(batchId,id),batchId
    )
    SELECT * FROM grouped WHERE (unfinished=1 OR startedAt>=:since)
        AND (:kind='ALL' OR kind=:kind)
        AND (:errors=0 OR error IS NOT NULL OR state IN ('FAILED','REVIEW_REQUIRED','UNKNOWN'))
    ORDER BY startedAt DESC,kind,id LIMIT :limit""")
    abstract fun observeBatches(since:Long,kind:String,errors:Boolean,limit:Int):Flow<List<OperationJournalRow>>

    // A whole batch must be resolved. Retain cancelled-copy stages, failed/retryable
    // items, unknown source outcomes and any pending private removal evidence.
    @Query("""SELECT b.id FROM import_batches b WHERE b.createdAt<:before
        AND NOT EXISTS(SELECT 1 FROM import_items i WHERE i.batchId=b.id AND
            NOT (i.state='COMPLETED' OR (i.state='SKIPPED' AND COALESCE(i.errorCode,'')='DUPLICATE_SKIPPED') OR
            (i.state='SOURCE_RETAINED' AND COALESCE(i.errorCode,'') IN ('MOVE_SOURCE_SKIPPED','DUPLICATE_KEEP_BOTH_SOURCE_RETAINED'))))
        AND NOT EXISTS(SELECT 1 FROM import_items i JOIN source_removal_attempts a ON a.itemId=i.id
            WHERE i.batchId=b.id AND (a.state NOT IN ('REMOVED','RETAINED') OR a.finishedAt IS NULL OR a.finishedAt>=:before))
        AND NOT EXISTS(SELECT 1 FROM import_items i JOIN media m ON m.id=i.id
            WHERE i.batchId=b.id AND m.addedAt>=:before)
        ORDER BY b.createdAt,b.id LIMIT 100""")
    protected abstract suspend fun resolvedImports(before: Long): List<String>
    @Query("""DELETE FROM source_removal_attempts WHERE state IN ('REMOVED','RETAINED')
        AND itemId IN (SELECT id FROM import_items WHERE batchId IN (:batches))""")
    protected abstract suspend fun eraseTerminalAttempts(batches: List<String>): Int
    @Query("DELETE FROM import_batches WHERE id IN (:batches)")
    protected abstract suspend fun eraseImports(batches: List<String>): Int
    @Query("""SELECT b.id FROM export_batches b WHERE b.createdAt<:before AND b.state IN ('FINISHED','CANCELLED')
        AND NOT EXISTS(SELECT 1 FROM export_items i WHERE i.batchId=b.id AND
            NOT (i.state IN ('COPIED','MOVED') OR (i.state='SKIPPED' AND i.destinationUri IS NULL)
                 OR (b.state='CANCELLED' AND i.state='QUEUED' AND i.destinationUri IS NULL)))
        AND NOT EXISTS(SELECT 1 FROM private_removals r JOIN export_items i ON i.id=r.exportItemId
            WHERE i.batchId=b.id AND (r.state!='DONE' OR r.createdAt>=:before))
        ORDER BY b.createdAt,b.id LIMIT 100""")
    protected abstract suspend fun resolvedExports(before: Long): List<String>
    @Query("""DELETE FROM private_removals WHERE state='DONE' AND exportItemId IN
        (SELECT id FROM export_items WHERE batchId IN (:batches))""")
    protected abstract suspend fun eraseExportRemovalEvidence(batches: List<String>): Int
    @Query("DELETE FROM export_batches WHERE id IN (:batches)")
    protected abstract suspend fun eraseExports(batches: List<String>): Int
    @Query("""DELETE FROM private_removals WHERE mediaId IN
        (SELECT r.mediaId FROM private_removals r WHERE r.purpose='PURGE' AND r.state='DONE'
        AND r.createdAt<:before AND NOT EXISTS(SELECT 1 FROM media m WHERE m.id=r.mediaId)
        ORDER BY r.createdAt,r.mediaId LIMIT 100)""")
    protected abstract suspend fun erasePurges(before: Long): Int

    /** Metadata only, bounded per transaction. Caller serializes against transfer workers. */
    @Transaction
    open suspend fun pruneResolved(before: Long,authorized: ()->Boolean): Int {
        require(before>=0);requireCatalogAccess(authorized)
        val imports=resolvedImports(before)
        val exports=resolvedExports(before)
        var removed=0
        if(imports.isNotEmpty()){
            eraseTerminalAttempts(imports)
            removed+=eraseImports(imports)
        }
        if(exports.isNotEmpty()){
            eraseExportRemovalEvidence(exports)
            removed+=eraseExports(exports)
        }
        removed+=erasePurges(before)
        requireCatalogAccess(authorized)
        return removed
    }
}
