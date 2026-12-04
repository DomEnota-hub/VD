package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PrivateRemovalDaoTest {
    private lateinit var db: CatalogDatabase
    private val hash="a".repeat(64)
    private fun media(id: String)=MediaEntity(id,"VIDEO","$id.bin",id,"$id.mp4","video/mp4",5L,1L,sha256=hash)
    @Before fun init() {db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()}
    @After fun close() {db.close()}

    @Test fun purgeIntentBlocksRestoreAndCompletionKeepsJournal()=runBlocking<Unit> {
        db.mediaDao().insert(media("a"))
        val stamp=db.trashDao().moveToTrash(listOf("a"),10).changed.single()
        val dao=db.privateRemovalDao()
        val record=dao.preparePurge("a",stamp.trashedAt,11){true}
        assertEquals(record,dao.preparePurge("a",stamp.trashedAt,12){true})
        assertTrue(db.trashDao().restore(listOf(stamp)).changed.isEmpty())
        assertNotNull(db.mediaDao().find("a"))
        assertTrue(dao.finish(record){true}) // synthetic caller, no filesystem access in DAO
        assertNull(db.mediaDao().find("a"))
        assertEquals("DONE",dao.find("a")?.state)
        assertFalse(dao.finish(record){true})
    }

    @Test fun verifiedExportKeepsHistoryWhenCatalogRowIsRemoved()=runBlocking<Unit> {
        db.mediaDao().insert(media("a"))
        val exports=db.exportDao()
        exports.enqueue("b","content://fixture/tree","MOVE","ORIGINAL","FLAT",listOf("a"),listOf("a.mp4"),1){true}
        exports.setState("b","RUNNING")
        val item=exports.next("b")!!
        exports.beginCreate(item.id);exports.reserve(item.id,"content://fixture/stage")
        exports.beginCopy(item.id);exports.verified(item.id,5,hash)
        exports.beginPublish(item.id,"a.mp4")
        exports.published(item.id,"content://fixture/final","SOURCE_RETAINED","PRIVATE_SOURCE_REMOVAL_NOT_ACCEPTED")
        val dao=db.privateRemovalDao()
        val record=dao.prepareExport(item.id,10){true}
        assertNotNull(db.mediaDao().find("a")?.trashedAt)
        assertTrue(dao.finish(record){true})
        assertNull(db.mediaDao().find("a"))
        assertEquals("MOVED",exports.item(item.id)?.state)
        assertEquals("content://fixture/final",exports.item(item.id)?.destinationUri)
    }

    @Test fun activeOrChangedTrashAndUnauthorizedIntentAreRejected()=runBlocking<Unit> {
        db.mediaDao().insert(media("a"))
        val dao=db.privateRemovalDao()
        assertTrue(runCatching {dao.preparePurge("a",10,10){true}}.isFailure)
        val stamp=db.trashDao().moveToTrash(listOf("a"),10).changed.single()
        assertTrue(runCatching {dao.preparePurge("a",stamp.trashedAt+1,12){true}}.isFailure)
        assertTrue(runCatching {dao.preparePurge("a",stamp.trashedAt,12){false}}.isFailure)
        assertNull(dao.find("a"));assertNotNull(db.mediaDao().find("a"))
    }
}
