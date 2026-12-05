package com.domenota.arcanum

import androidx.room.withTransaction
import com.domenota.arcanum.database.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Selection IDs live in SQLite, not an unbounded Compose set. Operations never touch originals. */
internal class BulkCatalog(private val db: CatalogDatabase,private val authorized: ()->Boolean) {
    private suspend fun write(block: ()->Unit)=withContext(Dispatchers.IO) {db.withTransaction {
        requireCatalogAccess(authorized);block();requireCatalogAccess(authorized)
    }}
    suspend fun allSelected(session:String,query:LibraryQuery):Boolean=withContext(Dispatchers.IO) {
        requireCatalogAccess(authorized)
        val plan=query.statementForRead()
        val sql="SELECT COUNT(*), SUM(CASE WHEN EXISTS (SELECT 1 FROM selection_entries s WHERE s.sessionId=? AND s.mediaId=chosen.id) THEN 1 ELSE 0 END) FROM (${plan.sql}) chosen"
        val all=db.openHelper.readableDatabase.query(androidx.sqlite.db.SimpleSQLiteQuery(sql,(listOf(session)+plan.args).toTypedArray())).use {cursor->
            cursor.moveToFirst() && cursor.getLong(0)>0 && cursor.getLong(0)==cursor.getLong(1)
        }
        requireCatalogAccess(authorized);all
    }
    suspend fun selectAll(session: String,query: LibraryQuery) {
        val plan=query.statementForRead()
        write {db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO selection_entries(sessionId,mediaId,createdAt) SELECT ?,id,? FROM (${plan.sql}) chosen",
            (listOf(session,System.currentTimeMillis())+plan.args).toTypedArray())}
    }
    /** Resolve both endpoints against the same transactional query snapshot. */
    suspend fun selectRange(session: String,query: LibraryQuery,first: MediaEntity,last: MediaEntity)=withContext(Dispatchers.IO) {
        db.withTransaction {
            requireCatalogAccess(authorized)
            val navigator=LibraryNavigator(db,authorized)
            val a=navigator.position(query,first).first
            val b=navigator.position(query,last).first
            check(a>0 && b>0) {"SELECTION_ENDPOINT_CHANGED"}
            val plan=query.statementForRead()
            val offset=minOf(a,b)-1
            val count=maxOf(a,b)-minOf(a,b)+1
            db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO selection_entries(sessionId,mediaId,createdAt) SELECT ?,id,? FROM (${plan.sql} LIMIT ? OFFSET ?) chosen",
                (listOf(session,System.currentTimeMillis())+plan.args+count+offset).toTypedArray())
            requireCatalogAccess(authorized)
        }
    }
    suspend fun markWatched(session:String,value:Boolean)=withContext(Dispatchers.IO) {
        db.withTransaction {
            requireCatalogAccess(authorized)
            val sql="SELECT m.id FROM media m JOIN selection_entries s ON s.mediaId=m.id WHERE s.sessionId=? AND m.kind='VIDEO' AND m.trashedAt IS NULL"
            val ids=db.openHelper.readableDatabase.query(androidx.sqlite.db.SimpleSQLiteQuery(sql,arrayOf(session))).use {cursor->
                buildList {while(cursor.moveToNext())add(cursor.getString(0))}
            }
            for(id in ids) {
                requireCatalogAccess(authorized)
                db.annotationDao().setWatched(id,value,authorized)
            }
            requireCatalogAccess(authorized)
        }
    }
    suspend fun favorite(session: String,value: Boolean)=write {
        db.openHelper.writableDatabase.execSQL("UPDATE media SET favorite=? WHERE trashedAt IS NULL AND id IN (SELECT mediaId FROM selection_entries WHERE sessionId=?)",arrayOf(if(value)1 else 0,session))
    }
    suspend fun category(session: String,id: String?)=withContext(Dispatchers.IO) {db.withTransaction {
        requireCatalogAccess(authorized)
        if(id!=null)requireNotNull(db.relationsDao().category(id))
        db.openHelper.writableDatabase.execSQL("UPDATE media SET categoryId=? WHERE trashedAt IS NULL AND (kind IN ('IMAGE','VIDEO') OR ? IS NULL) AND id IN (SELECT mediaId FROM selection_entries WHERE sessionId=?)",arrayOf(id,id,session))
        requireCatalogAccess(authorized)
    }}
    suspend fun links(session: String,kind: String,ids: Set<String>,remove: Boolean)=withContext(Dispatchers.IO) {db.withTransaction {
        requireCatalogAccess(authorized);require(ids.size<=200)
        val (table,column)=when(kind){"TAG"->"media_tags" to "tagId";"PERSON"->"media_people" to "personId";"COLLECTION"->"media_collections" to "collectionId";else->error("Unknown link")}
        for(id in ids) {
            requireCatalogAccess(authorized)
            if(remove)db.openHelper.writableDatabase.execSQL("DELETE FROM $table WHERE $column=? AND mediaId IN (SELECT m.id FROM media m JOIN selection_entries s ON s.mediaId=m.id WHERE s.sessionId=? AND m.trashedAt IS NULL)",arrayOf(id,session))
            else {
                if(kind=="COLLECTION")require(db.relationsDao().collection(id)?.kind=="PLAIN")
                val eligibility=if(kind=="TAG")"" else " AND m.kind IN ('IMAGE','VIDEO')"
                val extra=if(kind=="COLLECTION")",ordinal,season,episode" else ""
                val values=if(kind=="COLLECTION")",0,NULL,NULL" else ""
                db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO $table(mediaId,$column$extra) SELECT m.id,?$values FROM media m JOIN selection_entries s ON s.mediaId=m.id WHERE s.sessionId=? AND m.trashedAt IS NULL$eligibility",arrayOf(id,session))
            }
        }
        requireCatalogAccess(authorized)
    }}
    suspend fun trash(session: String):Long=withContext(Dispatchers.IO) {db.withTransaction {
        requireCatalogAccess(authorized)
        val stamp=db.selectionDao().nextTrashStamp(System.currentTimeMillis())
        val blocked="""NOT EXISTS(SELECT 1 FROM import_items i WHERE i.id=m.id AND i.state NOT IN ('COMPLETED','SOURCE_RETAINED'))
            AND NOT EXISTS(SELECT 1 FROM source_removal_attempts a WHERE a.itemId=m.id AND a.state IN ('REQUESTED','EXECUTING','UNKNOWN'))"""
        db.openHelper.writableDatabase.execSQL("UPDATE selection_entries SET expectedTrashAt=? WHERE sessionId=? AND mediaId IN (SELECT m.id FROM media m WHERE m.trashedAt IS NULL AND $blocked)",arrayOf(stamp,session))
        db.openHelper.writableDatabase.execSQL("UPDATE media SET trashedAt=? WHERE trashedAt IS NULL AND id IN (SELECT mediaId FROM selection_entries WHERE sessionId=? AND expectedTrashAt=?)",arrayOf(stamp,session,stamp))
        val sql=db.openHelper.writableDatabase
        val changed=sql.query(androidx.sqlite.db.SimpleSQLiteQuery(
            "SELECT COUNT(*) FROM selection_entries s JOIN media m ON m.id=s.mediaId WHERE s.sessionId=? AND s.expectedTrashAt=? AND m.trashedAt=?",
            arrayOf(session,stamp,stamp))).use{it.moveToFirst();it.getLong(0)}
        if(changed>0) {
            val receipt=bulkUndoSession(session)
            db.selectionDao().clear(receipt)
            sql.execSQL("""INSERT INTO selection_entries(sessionId,mediaId,createdAt,expectedTrashAt)
                SELECT ?,s.mediaId,?,? FROM selection_entries s JOIN media m ON m.id=s.mediaId
                WHERE s.sessionId=? AND s.expectedTrashAt=? AND m.trashedAt=?""",
                arrayOf(receipt,System.currentTimeMillis(),stamp,session,stamp,stamp))
            sql.execSQL("DELETE FROM selection_entries WHERE sessionId=? AND mediaId IN (SELECT mediaId FROM selection_entries WHERE sessionId=?)",
                arrayOf(session,receipt))
        }
        // Already-trashed rows from another catalog view cannot remain active.
        sql.execSQL("DELETE FROM selection_entries WHERE sessionId=? AND mediaId IN (SELECT id FROM media WHERE trashedAt IS NOT NULL)",arrayOf(session))
        requireCatalogAccess(authorized)
        changed
    }}
    suspend fun restore(session: String,undo: Boolean):Long=withContext(Dispatchers.IO) {db.withTransaction {
        requireCatalogAccess(authorized)
        val source=if(undo)bulkUndoSession(session) else session
        val stamp=if(undo)"AND s.expectedTrashAt=m.trashedAt" else ""
        val restored=db.openHelper.writableDatabase.compileStatement("""UPDATE media SET trashedAt=NULL WHERE id IN
            (SELECT m.id FROM media m JOIN selection_entries s ON s.mediaId=m.id WHERE s.sessionId=? AND m.trashedAt IS NOT NULL $stamp
            AND NOT EXISTS(SELECT 1 FROM private_removals r WHERE r.mediaId=m.id AND r.state='PENDING')
            AND NOT EXISTS(SELECT 1 FROM source_removal_attempts a WHERE a.itemId=m.id AND a.state IN ('REQUESTED','EXECUTING','UNKNOWN')))""").use{statement->statement.bindString(1,source);statement.executeUpdateDelete().toLong()}
        // Completed restores and receipts whose stamp has been superseded are no longer actionable.
        db.openHelper.writableDatabase.execSQL("""DELETE FROM selection_entries WHERE sessionId=?
            AND NOT EXISTS(SELECT 1 FROM media m WHERE m.id=selection_entries.mediaId AND m.trashedAt IS NOT NULL
            ${if(undo)"AND m.trashedAt=selection_entries.expectedTrashAt" else ""})""",arrayOf(source))
        requireCatalogAccess(authorized)
        restored
    }}
}

internal fun bulkUndoSession(session:String):String="undo:$session"

