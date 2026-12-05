package com.domenota.arcanum.database

import androidx.room.*

/** Durable intent for exact owned media bytes. History outlives the catalog row. */
@Entity(tableName="private_removals",indices=[Index("state")])
data class PrivateRemovalEntity(
    @PrimaryKey val mediaId: String,
    val storageName: String,
    val sizeBytes: Long,
    val sha256: String,
    val trashStamp: Long,
    val purpose: String,
    val exportItemId: String?,
    val createdAt: Long,
    val state: String = "PENDING"
)

@Dao
abstract class PrivateRemovalDao {
    @Query("SELECT * FROM private_removals WHERE mediaId=:id")
    abstract suspend fun find(id: String): PrivateRemovalEntity?
    @Query("SELECT * FROM private_removals WHERE state='PENDING' ORDER BY createdAt,mediaId LIMIT :limit")
    abstract suspend fun pending(limit: Int=100): List<PrivateRemovalEntity>
    @Query("SELECT * FROM media WHERE id=:id")
    protected abstract suspend fun media(id: String): MediaEntity?
    @Query("SELECT * FROM export_items WHERE id=:id")
    protected abstract suspend fun exportItem(id: String): ExportItemEntity?
    @Query("SELECT * FROM export_batches WHERE id=:id")
    protected abstract suspend fun exportBatch(id: String): ExportBatchEntity?
    @Query("""SELECT COUNT(*) FROM import_items WHERE id=:id AND
        (state NOT IN ('COMPLETED','SOURCE_RETAINED') OR
        (state='SOURCE_RETAINED' AND COALESCE(errorCode,'') NOT IN
        ('DUPLICATE_KEEP_BOTH_SOURCE_RETAINED','MOVE_SOURCE_SKIPPED')))""")
    protected abstract suspend fun unfinishedImport(id: String): Int
    @Query("SELECT COUNT(*) FROM source_removal_attempts WHERE itemId=:id AND state IN ('REQUESTED','EXECUTING','UNKNOWN')")
    protected abstract suspend fun uncertainSource(id: String): Int
    @Query("""SELECT COUNT(*) FROM export_items i JOIN export_batches b ON i.batchId=b.id
        WHERE i.mediaId=:id AND (:except IS NULL OR i.id!=:except) AND b.state!='CANCELLED'
        AND i.state NOT IN ('COPIED','MOVED','SKIPPED','SOURCE_RETAINED')""")
    protected abstract suspend fun competingExport(id: String,except: String?): Int
    @Query("SELECT COUNT(*) FROM media WHERE storageName=:name AND id!=:id")
    protected abstract suspend fun otherOwner(id: String,name: String): Int
    @Insert protected abstract suspend fun insert(row: PrivateRemovalEntity)
    @Query("SELECT MAX(trashedAt) FROM media")
    protected abstract suspend fun latestTrash(): Long?
    @Query("SELECT lastTime FROM trash_clock WHERE id=1")
    protected abstract suspend fun clock(): Long?
    @Upsert protected abstract suspend fun setClock(row: TrashClockEntity)
    @Query("UPDATE media SET trashedAt=:stamp WHERE id=:id AND trashedAt IS NULL")
    protected abstract suspend fun hideActive(id: String,stamp: Long): Int
    @Query("UPDATE collections SET coverMediaId=NULL WHERE coverMediaId=:id")
    protected abstract suspend fun clearCovers(id: String)
    @Query("DELETE FROM media WHERE id=:id AND trashedAt=:stamp AND storageName=:storage AND sizeBytes=:size AND sha256=:sha")
    protected abstract suspend fun deleteCatalog(id: String,stamp: Long,storage: String,size: Long,sha: String): Int
    @Query("UPDATE private_removals SET state='DONE' WHERE mediaId=:id AND state='PENDING'")
    protected abstract suspend fun done(id: String): Int
    @Query("UPDATE export_items SET state='MOVED',errorCode=NULL WHERE id=:id AND state='SOURCE_RETAINED' AND destinationUri IS NOT NULL")
    protected abstract suspend fun moved(id: String): Int

    @Query("""UPDATE import_items SET errorCode='MOVE_SOURCE_SKIPPED'
        WHERE id=:id AND state='SOURCE_RETAINED' AND errorCode='SOURCE_DELETE_NOT_ENABLED'
        AND EXISTS (SELECT 1 FROM import_batches b WHERE b.id=import_items.batchId AND b.mode='MOVE' AND b.runState='READY')
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId=:id AND a.state!='RETAINED')""")
    protected abstract suspend fun abandonUnstartedMoveForPurge(id:String):Int

    private suspend fun checkSource(row: MediaEntity,except: String?) {
        check(row.storageName=="${row.id}.bin" && row.id.matches(Regex("[A-Za-z0-9_-]{1,100}")))
        check(row.sizeBytes>=0 && row.sha256?.matches(Regex("[0-9a-f]{64}"))==true)
        check(otherOwner(row.id,row.storageName)==0)
        check(unfinishedImport(row.id)==0 && uncertainSource(row.id)==0 && competingExport(row.id,except)==0)
    }
    private fun matches(row: MediaEntity,record: PrivateRemovalEntity)=
        row.id==record.mediaId && row.storageName==record.storageName && row.sizeBytes==record.sizeBytes &&
            row.sha256==record.sha256 && row.trashedAt==record.trashStamp

    @Transaction
    open suspend fun preparePurge(id: String,stamp: Long,now: Long,authorized: ()->Boolean): PrivateRemovalEntity {
        requireCatalogAccess(authorized);require(now>=0 && stamp>=0)
        val row=requireNotNull(media(id))
        check(row.trashedAt==stamp)
        abandonUnstartedMoveForPurge(id)
        checkSource(row,null)
        val existing=find(id)
        if(existing!=null) {
            check(existing.state=="PENDING" && existing.purpose=="PURGE" && matches(row,existing))
            requireCatalogAccess(authorized)
            return existing
        }
        val record=PrivateRemovalEntity(id,row.storageName,row.sizeBytes,requireNotNull(row.sha256),stamp,"PURGE",null,now)
        insert(record);requireCatalogAccess(authorized);return record
    }

    /** Caller independently verified the final external object and holds the transfer mutex. */
    @Transaction
    open suspend fun prepareExport(itemId: String,now: Long,authorized: ()->Boolean): PrivateRemovalEntity {
        requireCatalogAccess(authorized);require(now>=0)
        val item=requireNotNull(exportItem(itemId))
        val batch=requireNotNull(exportBatch(item.batchId))
        check(batch.mode=="MOVE" && batch.state=="RUNNING" && item.state=="SOURCE_RETAINED" && item.destinationUri!=null)
        val row=requireNotNull(media(item.mediaId))
        check(row.sizeBytes==item.verifiedSize && row.sha256==item.verifiedSha256)
        checkSource(row,itemId)
        val existing=find(row.id)
        if(existing!=null) {
            check(existing.state=="PENDING" && existing.purpose=="EXPORT" && existing.exportItemId==itemId && matches(row,existing))
            requireCatalogAccess(authorized)
            return existing
        }
        check(row.trashedAt==null)
        val stamp=maxOf(now,Math.addExact(maxOf(clock() ?: -1,latestTrash() ?: -1),1))
        setClock(TrashClockEntity(lastTime=stamp));check(hideActive(row.id,stamp)==1)
        val record=PrivateRemovalEntity(row.id,row.storageName,row.sizeBytes,requireNotNull(row.sha256),stamp,"EXPORT",itemId,now)
        insert(record);requireCatalogAccess(authorized);return record
    }

    /** Only after exact owned file removal has been confirmed. Atomic catalog/history commit. */
    @Transaction
    open suspend fun finish(record: PrivateRemovalEntity,authorized: ()->Boolean): Boolean {
        requireCatalogAccess(authorized)
        val saved=find(record.mediaId) ?: return false
        if(saved.state!="PENDING" || saved!=record)return false
        val row=requireNotNull(media(record.mediaId));check(matches(row,record))
        checkSource(row,record.exportItemId)
        if(record.purpose=="EXPORT") {
            val item=requireNotNull(exportItem(requireNotNull(record.exportItemId)))
            check(item.mediaId==record.mediaId && item.verifiedSize==record.sizeBytes && item.verifiedSha256==record.sha256)
            check(moved(item.id)==1)
        } else check(record.purpose=="PURGE" && record.exportItemId==null)
        clearCovers(record.mediaId)
        check(deleteCatalog(record.mediaId,record.trashStamp,record.storageName,record.sizeBytes,record.sha256)==1)
        check(done(record.mediaId)==1)
        requireCatalogAccess(authorized);return true
    }
}
