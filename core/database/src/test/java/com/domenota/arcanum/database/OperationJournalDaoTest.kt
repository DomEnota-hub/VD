package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class OperationJournalDaoTest {
    private lateinit var db: CatalogDatabase
    private val hash="a".repeat(64)
    @Before fun init(){db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()}
    @After fun close(){db.close()}

    private suspend fun copyImport(batch: String,id: String,created: Long) {
        val dao=db.importDao()
        dao.enqueue(ImportBatchEntity(batch,"COPY",created),listOf(ImportItemEntity(id,batch,0,"content://fixture/$id","$id.mp4","video/mp4","VIDEO",5)))
        assertNotNull(dao.claimNext(batch))
        dao.markVerified(id,5,hash);dao.commitVerified(id,created+1)
        assertEquals(1,dao.finishCopy(id))
    }
    @Test fun removesOnlyResolvedOldBatchesAndNeverMedia()=runBlocking<Unit> {
        copyImport("old","a",1)
        copyImport("new","b",100)
        db.importDao().enqueue(ImportBatchEntity("unfinished","MOVE",1),listOf(
            ImportItemEntity("c","unfinished",0,"content://fixture/c","c.mp4","video/mp4","VIDEO",5)))
        val exports=db.exportDao()
        exports.enqueue("oldexport","content://fixture/tree","COPY","ORIGINAL","FLAT",listOf("a"),listOf("a.mp4"),1){true}
        assertEquals(1,exports.setState("oldexport","RUNNING"))
        val item=requireNotNull(exports.next("oldexport"))
        exports.beginCreate(item.id);exports.reserve(item.id,"content://fixture/stage")
        exports.beginCopy(item.id);exports.verified(item.id,5,hash);exports.beginPublish(item.id,"a.mp4")
        exports.published(item.id,"content://fixture/final","COPIED",null)
        exports.setState("oldexport","FINISHED")
        exports.enqueue("partial","content://fixture/tree","COPY","ORIGINAL","FLAT",listOf("b"),listOf("b.mp4"),1){true}
        val partial=requireNotNull(exports.next("partial"))
        exports.beginCreate(partial.id);exports.reserve(partial.id,"content://fixture/partial")
        exports.setState("partial","CANCELLED")
        assertEquals(2,db.operationJournalDao().pruneResolved(50){true})
        assertNull(db.importDao().batch("old"));assertNull(exports.batch("oldexport"))
        assertNotNull(db.mediaDao().find("a"));assertNotNull(db.mediaDao().find("b"))
        assertNotNull(db.importDao().batch("new"));assertNotNull(db.importDao().batch("unfinished"))
        assertNotNull(exports.item(partial.id))
        assertEquals(0,db.operationJournalDao().pruneResolved(50){true})
    }
    @Test fun batchHistoryAggregatesBeforeApplyingLimit()=runBlocking<Unit> {
        val dao=db.importDao()
        dao.enqueue(ImportBatchEntity("group","COPY",1),(0..2).map{i->
            ImportItemEntity("m$i","group",i,"content://fixture/$i","file$i.mp4","video/mp4","VIDEO",5)
        })
        assertNotNull(dao.claimNext("group"));dao.markVerified("m0",5,hash)
        dao.commitVerified("m0",2);dao.finishCopy("m0")
        val row=db.operationJournalDao().observeBatches(0,"IMPORT",false,1).first().single()
        assertEquals("group",row.id)
        assertEquals("1 / 3 файлов",row.name)
        assertEquals(15L,row.bytes)
        assertTrue(row.unfinished)
        assertEquals("PENDING",row.state)
    }
    @Test fun deniedCleanupLeavesHistory()=runBlocking<Unit> {
        copyImport("old","a",1)
        assertTrue(runCatching{db.operationJournalDao().pruneResolved(50){false}}.isFailure)
        assertNotNull(db.importDao().batch("old"))
        assertNotNull(db.mediaDao().find("a"))
    }
}
