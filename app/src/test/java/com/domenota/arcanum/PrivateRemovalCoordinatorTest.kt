package com.domenota.arcanum

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Real owned fixture bytes and Room. External destination is a disposable local fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PrivateRemovalCoordinatorTest {
    private lateinit var context: Context
    private lateinit var db: CatalogDatabase
    private lateinit var store: PrivateFileStore
    private var allowed=true
    private val bytes=ByteArray(8193){(it%251).toByte()}
    @Before fun init() {
        context=ApplicationProvider.getApplicationContext()
        db=Room.inMemoryDatabaseBuilder(context,CatalogDatabase::class.java).build()
        store=PrivateFileStore(context)
        allowed=true
    }
    @After fun close(){db.close()}
    private suspend fun material(id: String): Pair<MediaEntity,File> {
        val fixture=File(context.cacheDir,"$id.mp4").apply{writeBytes(bytes)}
        val receipt=store.importFile(id,fixture)
        val media=MediaEntity(id,"VIDEO","$id.bin",id,"$id.mp4","video/mp4",receipt.sizeBytes,1,sha256=receipt.sha256)
        db.mediaDao().insert(media)
        return media to store.file(receipt.uri)
    }
    private fun coordinator()=PrivateRemovalCoordinator(context,db){allowed}
    private suspend fun readyExport(media: MediaEntity): ExportItemEntity {
        val dao=db.exportDao()
        dao.enqueue("batch","content://fixture/tree","MOVE","ORIGINAL","FLAT",listOf(media.id),listOf(media.originalName),1){true}
        assertEquals(1,dao.setState("batch","RUNNING"))
        val item=requireNotNull(dao.next("batch"))
        assertEquals(1,dao.beginCreate(item.id))
        assertEquals(1,dao.reserve(item.id,"content://fixture/stage"))
        assertEquals(1,dao.beginCopy(item.id))
        assertEquals(1,dao.verified(item.id,media.sizeBytes,requireNotNull(media.sha256)))
        assertEquals(1,dao.beginPublish(item.id,media.originalName))
        assertEquals(1,dao.published(item.id,"content://fixture/final","SOURCE_RETAINED","PRIVATE_SOURCE_REMOVAL_PENDING"))
        return requireNotNull(dao.item(item.id))
    }
    @Test fun purgeUnlinksOwnedBytesAndKeepsOtherFiles()=runBlocking<Unit> {
        val (row,owned)=material("purge")
        val (_,other)=material("other")
        val stamp=db.trashDao().moveToTrash(listOf(row.id),10).changed.single()
        assertTrue(coordinator().purge(row.id,stamp.trashedAt))
        assertFalse(owned.exists());assertNull(db.mediaDao().find(row.id))
        assertEquals("DONE",db.privateRemovalDao().find(row.id)?.state)
        assertArrayEquals(bytes,other.readBytes())
    }
    @Test fun purgeRefusesChangedBytesAndRevokedAuthorization()=runBlocking<Unit> {
        val (row,owned)=material("changed")
        val stamp=db.trashDao().moveToTrash(listOf(row.id),10).changed.single()
        allowed=false
        assertTrue(runCatching{coordinator().purge(row.id,stamp.trashedAt)}.isFailure)
        assertNull(db.privateRemovalDao().find(row.id))
        allowed=true
        val changed=ByteArray(bytes.size){7}
        owned.writeBytes(changed)
        assertTrue(runCatching{coordinator().purge(row.id,stamp.trashedAt)}.isFailure)
        assertArrayEquals(changed,owned.readBytes())
        assertNotNull(db.mediaDao().find(row.id))
    }
    @Test fun exportRetainsSourceUntilPublishedDestinationRechecked()=runBlocking<Unit> {
        val (row,owned)=material("export")
        val item=readyExport(row)
        val destination=File(context.cacheDir,"exported.mp4").apply{writeBytes(bytes)}
        destination.writeBytes(ByteArray(bytes.size))
        suspend fun finish()=TransferCoordinator.consumer.withLock {
            coordinator().completeExportLocked(item.id){destination.readBytes().contentEquals(bytes)}
        }
        assertTrue(runCatching{finish()}.isFailure)
        assertArrayEquals(bytes,owned.readBytes())
        assertEquals("PENDING",db.privateRemovalDao().find(row.id)?.state)
        assertEquals("SOURCE_RETAINED",db.exportDao().item(item.id)?.state)
        destination.writeBytes(bytes)
        finish()
        assertFalse(owned.exists());assertNull(db.mediaDao().find(row.id))
        assertArrayEquals(bytes,destination.readBytes())
        assertEquals("MOVED",db.exportDao().item(item.id)?.state)
    }
    @Test fun interruptedPurgeAfterUnlinkFinishesOnlyItsOwnJournal()=runBlocking<Unit> {
        val (row,owned)=material("interrupted")
        val stamp=db.trashDao().moveToTrash(listOf(row.id),10).changed.single()
        db.privateRemovalDao().preparePurge(row.id,stamp.trashedAt,11){true}
        assertTrue(owned.delete())
        assertTrue(coordinator().purge(row.id,stamp.trashedAt))
        assertNull(db.mediaDao().find(row.id))
        assertEquals("DONE",db.privateRemovalDao().find(row.id)?.state)
    }
}
