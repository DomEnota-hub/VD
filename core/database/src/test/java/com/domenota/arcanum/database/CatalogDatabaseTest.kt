package com.domenota.arcanum.database

import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CatalogDatabaseTest {
    private lateinit var db: CatalogDatabase
    @Before fun create() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java)
            .allowMainThreadQueries().build()
    }
    @After fun close() = db.close()
    @Test fun categoryDeletionPreservesMediaAndBytes() = runBlocking {
        db.organizationDao().insertCategory(CategoryEntity("c", "Архив"))
        db.mediaDao().insert(MediaEntity("m", "IMAGE", "m.jpg", "Фото", "photo.jpg", "image/jpeg",
            5_000_000_000L, 1L, categoryId = "c"))
        db.organizationDao().deleteCategory("c")
        val item = db.mediaDao().find("m")!!
        assertNull(item.categoryId)
        assertEquals(5_000_000_000L, item.sizeBytes)
    }
    @Test fun trashRestorePreservesLinksAndProgress() = runBlocking {
        db.mediaDao().insert(MediaEntity("m", "VIDEO", "m.mp4", "Видео", "clip.mp4", "video/mp4", 9L, 1L, positionMs = 42L))
        db.organizationDao().insertTag(TagEntity("t", "Природа", "природа"))
        db.organizationDao().addTag(MediaTagEntity("m", "t"))
        db.mediaDao().setTrashed("m", 100L)
        assertEquals(0, db.mediaDao().activeCount())
        db.mediaDao().setTrashed("m", null)
        assertEquals(1, db.mediaDao().activeCount())
        assertEquals(42L, db.mediaDao().find("m")!!.positionMs)
        assertEquals(listOf("t"), db.organizationDao().tagIds("m"))
    }
    @Test fun duplicateLinkDoesNotDuplicateCount() = runBlocking {
        db.mediaDao().insert(MediaEntity("m", "IMAGE", "m.jpg", "Фото", "photo.jpg", "image/jpeg", 1, 1))
        db.organizationDao().insertTag(TagEntity("t", "Природа", "природа"))
        db.organizationDao().addTag(MediaTagEntity("m", "t"))
        db.organizationDao().addTag(MediaTagEntity("m", "t"))
        assertEquals(1, db.organizationDao().tagIds("m").size)
    }
}
