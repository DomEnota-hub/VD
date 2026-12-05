package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class ExportProgress(val total:Int,val processed:Int,val retained:Int,val review:Int,val skipped:Int,val publishedBytes:Long)

@Dao
abstract class ExportDao {
    @Insert protected abstract suspend fun insertBatch(row: ExportBatchEntity)
    @Insert protected abstract suspend fun insertItems(rows: List<ExportItemEntity>)
    @Query("SELECT * FROM export_batches WHERE id=:id") abstract suspend fun batch(id: String): ExportBatchEntity?
    @Query("SELECT * FROM export_items WHERE id=:id") abstract suspend fun item(id: String): ExportItemEntity?
    @Query("SELECT * FROM media WHERE id=:id AND trashedAt IS NULL") protected abstract suspend fun active(id: String): MediaEntity?
    @Query("SELECT * FROM export_batches ORDER BY createdAt DESC,id DESC LIMIT 50") abstract fun batches(): Flow<List<ExportBatchEntity>>
    @Query("SELECT * FROM export_batches ORDER BY createdAt DESC,id DESC LIMIT :limit")
    abstract fun historyBatches(limit:Int):Flow<List<ExportBatchEntity>>
    @Query("SELECT * FROM export_batches WHERE id=:id")
    abstract fun observeBatch(id:String):Flow<ExportBatchEntity?>
    @Query("SELECT * FROM export_items WHERE batchId=:id ORDER BY ordinal LIMIT :limit OFFSET :offset")
    abstract fun items(id: String,limit: Int = 50,offset: Int = 0): Flow<List<ExportItemEntity>>
    @Query("""SELECT COUNT(*) AS total,
        COALESCE(SUM(CASE WHEN state IN ('COPIED','MOVED','SKIPPED') THEN 1 ELSE 0 END),0) AS processed,
        COALESCE(SUM(CASE WHEN state='SOURCE_RETAINED' THEN 1 ELSE 0 END),0) AS retained,
        COALESCE(SUM(CASE WHEN state='REVIEW_REQUIRED' THEN 1 ELSE 0 END),0) AS review,
        COALESCE(SUM(CASE WHEN state='SKIPPED' THEN 1 ELSE 0 END),0) AS skipped,
        COALESCE(SUM(CASE WHEN state IN ('COPIED','MOVED','SOURCE_RETAINED') THEN verifiedSize ELSE 0 END),0) AS publishedBytes
        FROM export_items WHERE batchId=:id""")
    abstract fun observeProgress(id:String):Flow<ExportProgress>
    @Query("SELECT * FROM export_items WHERE batchId=:id AND state IN ('QUEUED','RESERVED','COPYING','VERIFIED') ORDER BY ordinal LIMIT 1")
    abstract suspend fun next(id: String): ExportItemEntity?
    @Query("""SELECT i.* FROM export_items i JOIN media m ON m.id=i.mediaId
        WHERE i.batchId=:id AND i.state='SOURCE_RETAINED' ORDER BY i.ordinal LIMIT 1""")
    abstract suspend fun nextRetained(id: String): ExportItemEntity?
    @Query("SELECT COUNT(*) FROM export_items WHERE batchId=:id AND state='REVIEW_REQUIRED'")
    abstract suspend fun reviewCount(id: String): Int
    @Query("""UPDATE export_batches SET state=:state WHERE id=:id AND state!='CANCELLED'
        AND (:state!='CANCELLED' OR NOT EXISTS (SELECT 1 FROM private_removals r
        JOIN export_items i ON i.id=r.exportItemId WHERE i.batchId=:id AND r.state='PENDING'))""")
    abstract suspend fun setState(id: String,state: String): Int
    @Query("UPDATE export_batches SET state='RUNNING' WHERE id=:id AND state IN ('PAUSED','RUNNING')")
    abstract suspend fun startRunning(id: String): Int
    @Query("UPDATE export_batches SET state='PAUSED' WHERE id=:id AND state='RUNNING'")
    abstract suspend fun pauseRunning(id: String): Int
    @Query("UPDATE export_items SET state='CREATING',errorCode=NULL WHERE id=:id AND state='QUEUED'")
    abstract suspend fun beginCreate(id: String): Int
    @Query("UPDATE export_items SET destinationUri=:uri,state='RESERVED' WHERE id=:id AND state='CREATING' AND destinationUri IS NULL")
    abstract suspend fun reserve(id: String,uri: String): Int
    @Query("UPDATE export_items SET state='COPYING',errorCode=NULL WHERE id=:id AND state IN ('RESERVED','COPYING') AND destinationUri IS NOT NULL")
    abstract suspend fun beginCopy(id: String): Int
    @Query("UPDATE export_items SET copiedBytes=:bytes WHERE id=:id AND state='COPYING' AND :bytes>=copiedBytes")
    abstract suspend fun progress(id: String,bytes: Long): Int
    @Query("UPDATE export_items SET state='VERIFIED',verifiedSize=:size,verifiedSha256=:sha,copiedBytes=:size WHERE id=:id AND state='COPYING'")
    abstract suspend fun verified(id: String,size: Long,sha: String): Int
    @Query("UPDATE export_items SET state='PUBLISHING',name=:name WHERE id=:id AND state='VERIFIED'")
    abstract suspend fun beginPublish(id: String,name: String): Int
    @Query("UPDATE export_items SET state=:state,destinationUri=:uri,errorCode=:reason WHERE id=:id AND state='PUBLISHING'")
    abstract suspend fun published(id: String,uri: String,state: String,reason: String?): Int
    @Query("UPDATE export_items SET errorCode=:reason WHERE id=:id AND state IN ('RESERVED','COPYING','VERIFIED')")
    abstract suspend fun pausedItem(id: String,reason: String): Int
    @Query("UPDATE export_items SET state='REVIEW_REQUIRED',errorCode=:reason WHERE id=:id AND state NOT IN ('COPIED','SOURCE_RETAINED','MOVED')")
    abstract suspend fun review(id: String,reason: String): Int
    @Query("UPDATE export_items SET state='REVIEW_REQUIRED',errorCode='DESTINATION_CREATE_OUTCOME_UNKNOWN' WHERE batchId=:batch AND state IN ('CREATING','PUBLISHING')")
    abstract suspend fun reconcileCreating(batch: String): Int
    @Query("UPDATE export_items SET state='SKIPPED',errorCode='NAME_CONFLICT_SKIPPED' WHERE id=:id AND state IN ('QUEUED','VERIFIED')")
    abstract suspend fun skip(id: String): Int
    @Query("UPDATE export_items SET backupUri=:uri WHERE id=:id AND state='PUBLISHING' AND backupUri IS NULL")
    abstract suspend fun recordBackup(id: String,uri: String): Int

    @Transaction
    open suspend fun enqueue(id: String,tree: String,mode: String,naming: String,layout: String,
        materialIds: List<String>, names: List<String>,now: Long,conflictPolicy: String="KEEP_BOTH",authorized: () -> Boolean) {
        requireCatalogAccess(authorized)
        require(mode in setOf("MOVE","COPY") && naming in setOf("ORIGINAL","CATALOG") && layout in setOf("FLAT","KIND","CATEGORY","COLLECTION","SERIES") &&
            conflictPolicy in setOf("KEEP_BOTH","SKIP","REPLACE_BACKUP"))
        require(materialIds.size in 1..500 && materialIds.distinct().size==materialIds.size && materialIds.size==names.size)
        if(batch(id)!=null) return
        val rows=materialIds.mapIndexed { ordinal,media ->
            val item=requireNotNull(active(media));require(item.sizeBytes>=0 && item.sha256?.matches(Regex("[0-9a-f]{64}"))==true)
            val name=names[ordinal];require(name.isNotBlank() && name.length<=250 && '/' !in name && '\\' !in name)
            ExportItemEntity(UUID.nameUUIDFromBytes("$id:$media".toByteArray(Charsets.UTF_8)).toString(),id,media,ordinal,name)
        }
        insertBatch(ExportBatchEntity(id,tree,mode,naming,layout,now,conflictPolicy=conflictPolicy))
        insertItems(rows);requireCatalogAccess(authorized)
    }
    @Query("SELECT m.* FROM media m JOIN selection_entries s ON s.mediaId=m.id WHERE s.sessionId=:session AND m.trashedAt IS NULL AND (:after IS NULL OR m.id>:after) ORDER BY m.id LIMIT 200")
    protected abstract suspend fun selectedPage(session: String,after: String?): List<MediaEntity>
    @Transaction
    open suspend fun enqueueSelection(id: String,tree: String,mode: String,naming: String,layout: String,
        session: String,now: Long,authorized: ()->Boolean,conflictPolicy: String="KEEP_BOTH",name: (MediaEntity)->String) {
        requireCatalogAccess(authorized)
        require(mode in setOf("MOVE","COPY") && naming in setOf("ORIGINAL","CATALOG") && layout in setOf("FLAT","KIND","CATEGORY","COLLECTION","SERIES") &&
            conflictPolicy in setOf("KEEP_BOTH","SKIP","REPLACE_BACKUP"))
        if(batch(id)!=null)return
        insertBatch(ExportBatchEntity(id,tree,mode,naming,layout,now,conflictPolicy=conflictPolicy))
        var after: String?=null;var ordinal=0
        while(true) {
            requireCatalogAccess(authorized)
            val page=selectedPage(session,after);if(page.isEmpty())break
            insertItems(page.map {media->
                require(media.sizeBytes>=0 && media.sha256?.matches(Regex("[0-9a-f]{64}"))==true)
                val resolved=name(media);require(resolved.isNotBlank() && resolved.length<=250 && '/' !in resolved && '\\' !in resolved)
                ExportItemEntity(UUID.nameUUIDFromBytes("$id:${media.id}".toByteArray(Charsets.UTF_8)).toString(),id,media.id,ordinal++,resolved)
            })
            after=page.last().id
        }
        require(ordinal>0);requireCatalogAccess(authorized)
    }

}
