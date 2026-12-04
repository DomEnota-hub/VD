package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class OperationJournalRow(val kind: String,val id: String,val batchId: String?,val name: String,
    val startedAt: Long,val state: String,val error: String?,val bytes: Long,val unfinished: Boolean)

@Dao
interface OperationJournalDao {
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
    fun observe(since: Long,kind: String,errors: Boolean,limit: Int=50,offset: Int=0): Flow<List<OperationJournalRow>>
}
