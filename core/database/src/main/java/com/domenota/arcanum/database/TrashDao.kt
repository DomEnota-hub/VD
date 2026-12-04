package com.domenota.arcanum.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class TrashStamp(val id: String, val trashedAt: Long)
data class TrashChange(val changed: List<TrashStamp>, val unchangedIds: List<String>)
data class TrashTotals(val count: Long, val bytes: Long)
data class CatalogStorageGroup(val kind: String, val inTrash: Boolean, val count: Long, val bytes: Long)

/**
 * Logical metadata operations only. Caller must enforce current UI authorization
 * and coordinate with future file-mutating operations. No filesystem calls.
 * Existing rows and links remain in place; no orphan cleanup or physical deletion.
 */
@Dao
abstract class TrashDao {
    @Query("""UPDATE media SET trashedAt = :now WHERE id = :id AND trashedAt IS NULL
        AND NOT EXISTS (SELECT 1 FROM import_items i WHERE i.id = media.id
            AND i.state NOT IN ('COMPLETED', 'SOURCE_RETAINED'))
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId = media.id
            AND a.state IN ('REQUESTED', 'EXECUTING', 'UNKNOWN'))""")
    protected abstract suspend fun markTrashed(id: String, now: Long): Int

    @Query("""UPDATE media SET trashedAt = NULL WHERE id = :id AND trashedAt = :expected
        AND NOT EXISTS (SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.state='PENDING')
        AND NOT EXISTS (SELECT 1 FROM source_removal_attempts a WHERE a.itemId = media.id
            AND a.state IN ('REQUESTED', 'EXECUTING', 'UNKNOWN'))""")
    protected abstract suspend fun restoreStamped(id: String, expected: Long): Int

    @Query("SELECT lastTime FROM trash_clock WHERE id=1") protected abstract suspend fun clock(): Long?
    @Query("SELECT MAX(trashedAt) FROM media") protected abstract suspend fun latestTrash(): Long?
    @androidx.room.Upsert protected abstract suspend fun setClock(row: TrashClockEntity)

    /** Bounded atomic chunk; repeated requests do not reset existing deletion dates. */
    @Transaction
    open suspend fun moveToTrash(ids: List<String>, now: Long): TrashChange {
        require(now >= 0L && ids.size in 1..200 && ids.all { it.isNotBlank() })
        val changed = mutableListOf<TrashStamp>()
        val unchanged = mutableListOf<String>()
        val stamp=maxOf(now,Math.addExact(maxOf(clock() ?: -1,latestTrash() ?: -1),1))
        setClock(TrashClockEntity(lastTime=stamp))
        for (id in ids.distinct()) {
            if (markTrashed(id, stamp) == 1) changed += TrashStamp(id, stamp)
            else unchanged += id
        }
        return TrashChange(changed, unchanged)
    }

    /** Explicit restore/undo against the timestamp shown by the current UI. */
    @Transaction
    open suspend fun restore(stamps: List<TrashStamp>): TrashChange {
        require(stamps.size in 1..200 && stamps.all { it.id.isNotBlank() && it.trashedAt >= 0L })
        require(stamps.map { it.id }.distinct().size == stamps.size)
        val changed = mutableListOf<TrashStamp>()
        val unchanged = mutableListOf<String>()
        for (stamp in stamps) {
            if (restoreStamped(stamp.id, stamp.trashedAt) == 1) changed += stamp
            else unchanged += stamp.id
        }
        return TrashChange(changed, unchanged)
    }

    @Query("""SELECT * FROM media WHERE trashedAt IS NOT NULL
        AND (:kind IS NULL OR kind = :kind)
        AND (:beforeTime IS NULL OR trashedAt < :beforeTime
            OR (trashedAt = :beforeTime AND id < :beforeId))
        ORDER BY trashedAt DESC, id DESC LIMIT :limit""")
    protected abstract suspend fun queryPage(kind: String?, beforeTime: Long?,
        beforeId: String?, limit: Int): List<MediaEntity>

    suspend fun page(kind: String? = null, before: TrashStamp? = null,
                     limit: Int = 100): List<MediaEntity> {
        require(kind == null || kind in setOf("IMAGE", "VIDEO", "PDF"))
        require(limit in 1..200)
        require(before == null || (before.id.isNotBlank() && before.trashedAt >= 0L))
        return queryPage(kind, before?.trashedAt, before?.id, limit)
    }

    @Query("""SELECT COUNT(*) AS count, COALESCE(SUM(sizeBytes),0) AS bytes
        FROM media WHERE trashedAt IS NOT NULL""")
    abstract fun observeTotals(): Flow<TrashTotals>

    /** Catalog accounting, not measured filesystem usage or freed capacity. */
    @Query("""SELECT kind, (trashedAt IS NOT NULL) AS inTrash, COUNT(*) AS count,
        COALESCE(SUM(sizeBytes),0) AS bytes FROM media GROUP BY kind, (trashedAt IS NOT NULL)
        ORDER BY inTrash, kind""")
    abstract fun observeCatalogStorage(): Flow<List<CatalogStorageGroup>>

    @Query("""SELECT COUNT(*) AS count, COALESCE(SUM(sizeBytes),0) AS bytes FROM media
        WHERE trashedAt IS NOT NULL AND trashedAt >= 0 AND trashedAt <= :through
        AND NOT EXISTS (SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.purpose='EXPORT' AND r.state='PENDING')""")
    protected abstract suspend fun queryExpiredTotals(through: Long): TrashTotals

    @Query("""SELECT id,trashedAt FROM media WHERE trashedAt IS NOT NULL AND trashedAt>=0 AND trashedAt<=:through
        AND (:afterTime IS NULL OR trashedAt>:afterTime OR (trashedAt=:afterTime AND id>:afterId))
        AND NOT EXISTS (SELECT 1 FROM private_removals r WHERE r.mediaId=media.id AND r.purpose='EXPORT' AND r.state='PENDING')
        ORDER BY trashedAt,id LIMIT :limit""")
    protected abstract suspend fun queryExpiredPage(through: Long,afterTime: Long?,afterId: String?,limit: Int): List<TrashStamp>

    suspend fun expiredPage(through: Long,after: TrashStamp?=null,limit: Int=100): List<TrashStamp> {
        require(through>=0 && limit in 1..200)
        return queryExpiredPage(through,after?.trashedAt,after?.id,limit)
    }

    /** Read-only preview for retention changes; never schedules or performs cleanup. */
    suspend fun expiredTotals(through: Long?): TrashTotals {
        if (through == null) return TrashTotals(0, 0)
        require(through >= 0L)
        return queryExpiredTotals(through)
    }
}
