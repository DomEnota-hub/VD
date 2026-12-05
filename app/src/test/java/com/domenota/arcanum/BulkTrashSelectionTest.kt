package com.domenota.arcanum

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class BulkTrashSelectionTest {
    private lateinit var db:CatalogDatabase
    private var allowed=true
    @Before fun init(){
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),CatalogDatabase::class.java).build()
        allowed=true
    }
    @After fun close(){db.close()}
    private suspend fun material(id:String,size:Long) {
        db.mediaDao().insert(MediaEntity(id,"VIDEO","$id.bin",id,"$id.mp4","video/mp4",size,1))
    }
    @Test fun trashClearsActiveTotalsAndUndoSurvivesFreshSelection()=runBlocking<Unit> {
        material("a",10);material("b",20);material("c",30)
        val session="session"
        val bulk=BulkCatalog(db){allowed}
        db.selectionDao().toggle(session,"a"){true}
        db.selectionDao().toggle(session,"b"){true}
        assertEquals(2L,bulk.trash(session))
        assertEquals(SelectionTotals(0,0),db.selectionDao().totals(session).first())
        assertEquals(SelectionTotals(2,30),db.selectionDao().totals(bulkUndoSession(session)).first())
        db.selectionDao().toggle(session,"c"){true}
        bulk.restore(session,true)
        assertNull(db.mediaDao().find("a")?.trashedAt)
        assertNull(db.mediaDao().find("b")?.trashedAt)
        assertEquals(listOf("c"),db.selectionDao().page(session))
        assertEquals(0L,db.selectionDao().count(bulkUndoSession(session)))
    }
    @Test fun staleUndoCannotRestoreLaterTrashAndAuthorizationIsRequired()=runBlocking<Unit> {
        material("a",10)
        val bulk=BulkCatalog(db){allowed}
        db.selectionDao().toggle("s","a"){true}
        bulk.trash("s")
        val first=requireNotNull(db.mediaDao().find("a")?.trashedAt)
        db.trashDao().restore(listOf(TrashStamp("a",first)))
        val later=db.trashDao().moveToTrash(listOf("a"),first+1).changed.single().trashedAt
        allowed=false
        assertTrue(runCatching{bulk.restore("s",true)}.isFailure)
        allowed=true
        bulk.restore("s",true)
        assertEquals(later,db.mediaDao().find("a")?.trashedAt)
        assertEquals(0L,db.selectionDao().count(bulkUndoSession("s")))
    }
    @Test fun restoreRemovesOnlyRestoredSelection()=runBlocking<Unit> {
        material("a",10);material("b",20)
        db.trashDao().moveToTrash(listOf("a","b"),10)
        db.selectionDao().toggle("s","a"){true}
        db.selectionDao().toggle("s","b"){true}
        BulkCatalog(db){allowed}.restore("s",false)
        assertEquals(SelectionTotals(0,0),db.selectionDao().totals("s").first())
        assertNull(db.mediaDao().find("a")?.trashedAt)
        assertNull(db.mediaDao().find("b")?.trashedAt)
    }
}
