package com.domenota.arcanum.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName="selection_entries",primaryKeys=["sessionId","mediaId"],foreignKeys=[
    ForeignKey(entity=MediaEntity::class,parentColumns=["id"],childColumns=["mediaId"],onDelete=ForeignKey.CASCADE)
],indices=[Index("mediaId"),Index("createdAt")])
data class SelectionEntryEntity(val sessionId: String,val mediaId: String,val createdAt: Long,val expectedTrashAt: Long?=null)
@Entity(tableName="trash_clock")
data class TrashClockEntity(@PrimaryKey val id: Int=1,val lastTime: Long)
data class SelectionTotals(val count: Long,val bytes: Long)

@Dao
abstract class SelectionDao {
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun add(row: SelectionEntryEntity)
    @Query("SELECT COUNT(*) FROM selection_entries WHERE sessionId=:session AND mediaId=:id") protected abstract suspend fun selected(session: String,id: String): Int
    @Transaction open suspend fun toggle(session: String,id: String,authorized: ()->Boolean) {
        requireCatalogAccess(authorized)
        if(selected(session,id)>0)remove(session,id)else add(SelectionEntryEntity(session,id,System.currentTimeMillis()))
        requireCatalogAccess(authorized)
    }
    @Query("DELETE FROM selection_entries WHERE sessionId=:session AND mediaId=:id") abstract suspend fun remove(session: String,id: String)
    @Query("DELETE FROM selection_entries WHERE sessionId=:session") abstract suspend fun clear(session: String)
    @Query("SELECT mediaId FROM selection_entries WHERE sessionId=:session AND mediaId IN (:ids)")
    abstract fun visible(session: String,ids: List<String>): Flow<List<String>>
    @Query("SELECT COUNT(*) AS count,COALESCE(SUM(m.sizeBytes),0) AS bytes FROM selection_entries s JOIN media m ON m.id=s.mediaId WHERE s.sessionId=:session")
    abstract fun totals(session: String): Flow<SelectionTotals>
    @Query("SELECT COUNT(*) AS count,COALESCE(SUM(m.sizeBytes),0) AS bytes FROM selection_entries s JOIN media m ON m.id=s.mediaId WHERE s.sessionId=:session AND s.expectedTrashAt=m.trashedAt")
    abstract fun undoTotals(session:String):Flow<SelectionTotals>
    @Query("SELECT mediaId FROM selection_entries WHERE sessionId=:session AND (:after IS NULL OR mediaId>:after) ORDER BY mediaId LIMIT :limit")
    abstract suspend fun page(session: String,after: String?=null,limit: Int=200): List<String>
    @Query("SELECT COUNT(*) FROM selection_entries WHERE sessionId=:session") abstract suspend fun count(session: String): Long
    @Query("""DELETE FROM selection_entries WHERE sessionId IN (SELECT sessionId FROM selection_entries
        WHERE sessionId NOT IN (:live) GROUP BY sessionId HAVING MAX(createdAt)<:cutoff)""")
    abstract suspend fun cleanStale(cutoff: Long,live: List<String>): Int
    @Query("SELECT lastTime FROM trash_clock WHERE id=1") protected abstract suspend fun clock(): Long?
    @Query("SELECT MAX(trashedAt) FROM media") protected abstract suspend fun latestTrash(): Long?
    @Upsert protected abstract suspend fun setClock(row: TrashClockEntity)
    @Transaction
    open suspend fun nextTrashStamp(now: Long): Long {
        require(now>=0)
        val previous=maxOf(clock() ?: -1,latestTrash() ?: -1)
        val next=maxOf(now,Math.addExact(previous,1));setClock(TrashClockEntity(lastTime=next));return next
    }
}
