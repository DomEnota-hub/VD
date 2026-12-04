package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class TrashDaoTest {
    private lateinit var db: CatalogDatabase
    private val trash get() = db.trashDao()
    private val media get() = db.mediaDao()
    private val sha = "a".repeat(64)
    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()

    private fun row(id: String, kind: String = "VIDEO", size: Long = 5_000_000_000L) =
        MediaEntity(id, kind, "$id.bin", "Title", "$id.original", "video/mp4", size, 1,
            sha256 = sha, favorite = true, positionMs = 42L)

    @Test fun logicalTrashAndRestoreKeepFullRowAndExistingLinks() = runBlocking<Unit> {
        val org = db.organizationDao()
        org.insertCategory(CategoryEntity("c", "Категория"))
        org.insertTag(TagEntity("t", "Тег", "тег"))
        val original = row("a").copy(categoryId = "c")
        media.insert(original)
        org.addTag(MediaTagEntity("a", "t"))
        val result = trash.moveToTrash(listOf("a", "a", "missing"), 100)
        assertEquals(listOf(TrashStamp("a", 100)), result.changed)
        assertEquals(listOf("missing"), result.unchangedIds)
        assertEquals(original.copy(trashedAt = 100), media.find("a"))
        assertEquals(0, media.activeCount())
        assertEquals(listOf("t"), org.tagIds("a"))
        assertEquals(listOf(TrashStamp("a", 100)), trash.restore(result.changed).changed)
        assertEquals(original, media.find("a"))
        assertEquals(listOf("t"), org.tagIds("a"))
        assertEquals(1, media.activeCount())
    }

    @Test fun repeatedTrashDoesNotResetDeadlineAndStaleUndoDoesNotRestoreNewTrash() = runBlocking<Unit> {
        media.insert(row("a"))
        val old = trash.moveToTrash(listOf("a"), 100).changed
        assertTrue(trash.moveToTrash(listOf("a"), 200).changed.isEmpty())
        assertEquals(100L, media.find("a")!!.trashedAt)
        trash.restore(old)
        trash.moveToTrash(listOf("a"), 300)
        assertEquals(listOf("a"), trash.restore(old).unchangedIds)
        assertEquals(300L, media.find("a")!!.trashedAt)
    }

    @Test fun deletedCategoryIsNotRecreatedOnRestore() = runBlocking<Unit> {
        db.organizationDao().insertCategory(CategoryEntity("c", "Категория"))
        media.insert(row("a").copy(categoryId = "c"))
        val stamp = trash.moveToTrash(listOf("a"), 100).changed
        db.organizationDao().deleteCategory("c")
        trash.restore(stamp)
        assertNull(media.find("a")!!.categoryId)
        assertNull(media.find("a")!!.trashedAt)
    }

    @Test fun keysetPagesAndKindFilterExcludeActiveAndHandleSameTimestamp() = runBlocking<Unit> {
        for (id in listOf("a","b","c","active")) media.insert(row(id))
        media.insert(row("pdf", "PDF"))
        trash.moveToTrash(listOf("a","b","c","pdf"), 100)
        val first = trash.page(limit = 2)
        assertEquals(listOf("pdf","c"), first.map { it.id })
        val last = first.last()
        val second = trash.page(before = TrashStamp(last.id, last.trashedAt!!), limit = 2)
        assertEquals(listOf("b","a"), second.map { it.id })
        assertEquals(listOf("c","b","a"), trash.page("VIDEO").map { it.id })
    }

    @Test fun totalsUseLongAndSeparateTrashFromActive() = runBlocking<Unit> {
        media.insert(row("a"))
        media.insert(row("b"))
        media.insert(row("c","IMAGE", 2L))
        trash.moveToTrash(listOf("a"),100)
        assertEquals(TrashTotals(1,5_000_000_000L), trash.observeTotals().first())
        val groups = trash.observeCatalogStorage().first()
        assertEquals(3L, groups.sumOf { it.count })
        assertEquals(10_000_000_002L, groups.sumOf { it.bytes })
        assertEquals(5_000_000_000L, groups.single { it.inTrash }.bytes)
        assertEquals(5_000_000_002L, groups.filterNot { it.inTrash }.sumOf { it.bytes })
    }

    @Test fun expiredPageUsesConfirmedCutoffAndStableTies() = runBlocking<Unit> {
        for(id in listOf("a","b","c","d"))media.insert(row(id))
        trash.moveToTrash(listOf("b","a"),100)
        trash.moveToTrash(listOf("c"),101)
        val first=trash.expiredPage(101,limit=1).single()
        assertEquals(TrashStamp("a",100),first)
        val second=trash.expiredPage(101,first,1).single()
        assertEquals(TrashStamp("b",100),second)
        assertEquals(listOf(TrashStamp("c",101)),trash.expiredPage(101,second))
        assertEquals(3L,trash.expiredTotals(101).count)
        assertTrue(trash.expiredPage(99).isEmpty())
        assertNull(media.find("d")?.trashedAt)
    }

    @Test fun expiryPreviewIsInclusiveAndNeverMutates() = runBlocking<Unit> {
        media.insert(row("a"))
        media.insert(row("b"))
        trash.moveToTrash(listOf("a"),100)
        trash.moveToTrash(listOf("b"),101)
        assertEquals(TrashTotals(0,0), trash.expiredTotals(null))
        assertEquals(TrashTotals(0,0), trash.expiredTotals(99))
        assertEquals(TrashTotals(1,5_000_000_000L), trash.expiredTotals(100))
        assertEquals(TrashTotals(2,10_000_000_000L), trash.expiredTotals(101))
        assertEquals(2, trash.page().size)
    }

    @Test fun unfinishedImportAndUncertainSourceRemovalPreventTrashMutation() = runBlocking<Unit> {
        val imports = db.importDao()
        val uri = "content://media/external/video/media/123"
        imports.enqueue(ImportBatchEntity("b","MOVE",1),
            listOf(ImportItemEntity("a","b",0,uri,"a.mp4","video/mp4","VIDEO",5_000_000_000L)))
        imports.claimNext()
        imports.markVerified("a",5_000_000_000L,sha)
        imports.commitVerified("a",2)
        assertEquals(listOf("a"), trash.moveToTrash(listOf("a"),100).unchangedIds)
        imports.retainMoveSource("a","SOURCE_DELETE_NOT_ENABLED")
        db.sourceRemovalDao().recordIntent("attempt","a",SourceRemovalProof(uri,"external/video/123",
            SourceRemovalRoute.MEDIASTORE,5_000_000_000L,sha,"a.bin",5_000_000_000L,sha),3)
        assertTrue(trash.moveToTrash(listOf("a"),101).changed.isEmpty())
        db.sourceRemovalDao().recoverInterrupted(4)
        assertTrue(trash.moveToTrash(listOf("a"),102).changed.isEmpty())
        assertNull(media.find("a")!!.trashedAt)
    }

    @Test fun invalidRequestsAreRejectedBeforeMutation() = runBlocking<Unit> {
        media.insert(row("a"))
        assertTrue(runCatching { trash.moveToTrash(listOf("a"),-1) }.isFailure)
        assertTrue(runCatching { trash.moveToTrash(listOf("a",""),100) }.isFailure)
        assertTrue(runCatching { trash.moveToTrash(List(201) { "a" },100) }.isFailure)
        assertNull(media.find("a")!!.trashedAt)
        assertTrue(runCatching { trash.page(limit = 201) }.isFailure)
        assertTrue(runCatching { trash.page("UNKNOWN") }.isFailure)
    }
}
