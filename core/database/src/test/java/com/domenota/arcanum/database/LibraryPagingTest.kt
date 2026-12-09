package com.domenota.arcanum.database

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** Actual Room PagingSource loads, not only COUNT(*) generated SQL. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26,35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LibraryPagingTest {
    private lateinit var db: CatalogDatabase
    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()
    private fun row(id: Int) = MediaEntity("item$id", "IMAGE", "item$id.bin", "Фото $id", "$id.png", "image/png", 10, id.toLong())
    private suspend fun page(source: PagingSource<Int,MediaEntity>, key: Int? = null): PagingSource.LoadResult.Page<Int,MediaEntity> {
        val params = if (key == null) PagingSource.LoadParams.Refresh<Int>(null, 2, false)
            else PagingSource.LoadParams.Append(key, 2, false)
        val result = withContext(Dispatchers.IO) { source.load(params) }
        assertTrue("Expected actual Room page, got $result", result is PagingSource.LoadResult.Page)
        return result as PagingSource.LoadResult.Page<Int,MediaEntity>
    }
    @Test fun actualRefreshAndAppendAreBoundedOrderedAndExcludeTrash() = runBlocking {
        repeat(7) { db.mediaDao().insert(row(it).copy(trashedAt = if (it == 6) 20 else null)) }
        val source = db.mediaDao().libraryPages(LibraryQuery().build())
        val first = page(source)
        assertEquals(listOf("item5", "item4"), first.data.map { it.id })
        val second = page(source, requireNotNull(first.nextKey))
        assertEquals(listOf("item3", "item2"), second.data.map { it.id })
        val last = page(source, requireNotNull(second.nextKey))
        assertEquals(listOf("item1", "item0"), last.data.map { it.id })
        assertNull(last.nextKey)
    }
    @Test fun placeholderCountsKeepAbsolutePositionsAcrossRefreshAndAppend()=runBlocking{
        repeat(30){db.mediaDao().insert(row(it))}
        val source=db.mediaDao().libraryPages(LibraryQuery().build())
        val result=withContext(Dispatchers.IO){source.load(PagingSource.LoadParams.Refresh(12,6,true))}
        assertTrue(result is PagingSource.LoadResult.Page)
        val middle=result as PagingSource.LoadResult.Page<Int,MediaEntity>
        assertEquals(12,middle.itemsBefore)
        assertEquals(12,middle.itemsAfter)
        assertEquals("item17",middle.data.first().id)
        assertEquals(30,middle.itemsBefore+middle.data.size+middle.itemsAfter)
        val next=withContext(Dispatchers.IO){source.load(PagingSource.LoadParams.Append(requireNotNull(middle.nextKey),6,true))}
        assertTrue(next is PagingSource.LoadResult.Page)
        assertEquals("item11",(next as PagingSource.LoadResult.Page<Int,MediaEntity>).data.first().id)
    }
    @Test fun favoriteMutationInvalidatesLoadedSourceAndNewQuerySeesTrashChange() = runBlocking {
        db.mediaDao().insert(row(1))
        val query = LibraryQuery(scope = LibraryScope.FAVORITES)
        val source = db.mediaDao().libraryPages(query.build())
        assertTrue(page(source).data.isEmpty())
        val invalidated = CompletableDeferred<Unit>()
        source.registerInvalidatedCallback { invalidated.complete(Unit) }
        db.mediaDao().setActiveFavorite("item1", true)
        db.invalidationTracker.refreshVersionsAsync()
        withTimeout(10_000) { invalidated.await() }
        assertTrue(source.invalid)
        assertEquals(listOf("item1"), page(db.mediaDao().libraryPages(query.build())).data.map { it.id })
        db.trashDao().moveToTrash(listOf("item1"), 50)
        assertTrue(page(db.mediaDao().libraryPages(query.build())).data.isEmpty())
        assertEquals(listOf("item1"), page(db.mediaDao().libraryPages(LibraryQuery(scope = LibraryScope.TRASH).build())).data.map { it.id })
    }
}
