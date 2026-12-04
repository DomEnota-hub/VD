package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName="metadata_jobs",foreignKeys=[ForeignKey(entity=MediaEntity::class,parentColumns=["id"],
    childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)],indices=[Index("state")])
data class MetadataJobEntity(@PrimaryKey val mediaId: String,val state: String,val updatedAt: Long)
data class FileMetadata(val width: Int?=null,val height: Int?=null,val durationMs: Long?=null,val pageCount: Int?=null)

@Dao
abstract class MetadataDao {
    @Query("""SELECT m.* FROM media m WHERE m.trashedAt IS NULL AND NOT EXISTS
        (SELECT 1 FROM metadata_jobs j WHERE j.mediaId=m.id)
        AND ((m.kind IN ('IMAGE','VIDEO') AND (m.width IS NULL OR m.height IS NULL))
          OR (m.kind='VIDEO' AND m.durationMs IS NULL) OR (m.kind='PDF' AND m.pageCount IS NULL))
        ORDER BY m.addedAt,m.id LIMIT 1""")
    abstract suspend fun next(): MediaEntity?
    @Query("SELECT COUNT(*) FROM metadata_jobs WHERE state='FAILED'")
    abstract fun failedCount(): Flow<Int>
    @Query("DELETE FROM metadata_jobs WHERE state='FAILED'")
    abstract suspend fun retryFailures(): Int
    @Upsert protected abstract suspend fun put(row: MetadataJobEntity)
    @Query("""UPDATE media SET width=COALESCE(width,:width),height=COALESCE(height,:height),
        durationMs=COALESCE(durationMs,:duration),pageCount=COALESCE(pageCount,:pages)
        WHERE id=:id AND storageName=:storage AND sizeBytes=:size AND sha256 IS :sha AND trashedAt IS NULL""")
    protected abstract suspend fun save(id: String,storage: String,size: Long,sha: String?,
        width: Int?,height: Int?,duration: Long?,pages: Int?): Int
    @Transaction
    open suspend fun finish(row: MediaEntity,data: FileMetadata?,now: Long,authorized: ()->Boolean) {
        requireCatalogAccess(authorized)
        val updated=save(row.id,row.storageName,row.sizeBytes,row.sha256,data?.width,data?.height,data?.durationMs,data?.pageCount)
        if(updated==1)put(MetadataJobEntity(row.id,if(data==null)"FAILED" else "DONE",now))
        requireCatalogAccess(authorized)
    }
}
