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
    @Test fun metadataEditReusesNormalizedTagsAndFiltersWithoutChangingOriginal() = runBlocking {
        val row = MediaEntity("m", "IMAGE", "m.bin", "Фото", "photo.jpg", "image/jpeg", 5000000000L, 1)
        db.mediaDao().insert(row)
        val org = db.organizationDao()
        org.saveMetadata("m", "Новое название", "Описание", "Архив", listOf("Природа", "ПРИРОДА"), authorized = { true })
        val saved = requireNotNull(db.mediaDao().find("m"))
        assertEquals(row.copy(title = "Новое название", description = "Описание", categoryId = saved.categoryId), saved)
        val tag = org.tagIds("m").single()
        assertEquals(listOf("Природа"), org.materialMetadata(saved).tags)
        assertEquals(1, db.mediaDao().libraryCount(LibraryQuery(categoryId = saved.categoryId, tagId = tag).build(true)))
        assertTrue(runCatching { org.saveMetadata("m", "Отмена", "", "", emptyList(), authorized = { false }) }.isFailure)
        assertEquals(saved, db.mediaDao().find("m"))
    }

    @Test fun assignmentUsesExactAliasesAndNeverOverwritesExistingRows() = runBlocking {
        val dao=db.relationsDao()
        dao.saveTag("t","Природа",listOf("Лес"),emptyList()){true}
        assertEquals(listOf("t"),dao.assignmentMatches("TAG"," ЛЕС "){true})
        assertEquals("t",dao.createOrSelectAssignment("TAG","лес"){true})
        assertEquals("Природа",dao.tag("t")?.name)
        val a=dao.createOrSelectAssignment("COLLECTION","Архив"){true}
        assertEquals(a,dao.createOrSelectAssignment("COLLECTION","АРХИВ"){true})
        assertTrue(runCatching{dao.createOrSelectAssignment("PERSON","Имя"){false}}.isFailure)
        assertTrue(dao.assignmentMatches("PERSON","Имя"){true}.isEmpty())
    }

    @Test fun explicitCategoryIdentityDoesNotChooseAnotherSameNamedCategory() = runBlocking {
        val dao=db.relationsDao()
        dao.saveCategory(CategoryEntity("a","Архив")){true}
        dao.saveCategory(CategoryEntity("b","Архив")){true}
        db.mediaDao().insert(MediaEntity("m","IMAGE","m.bin","Фото","photo.jpg","image/jpeg",1,1,categoryId="b"))
        val org=db.organizationDao()
        org.saveMetadata("m","Фото","","",emptyList(),{true},categorySelection=MetadataCategorySelection("b"))
        assertEquals("b",db.mediaDao().find("m")?.categoryId)
        org.saveMetadata("m","Фото","","",emptyList(),{true},categorySelection=MetadataCategorySelection(null))
        assertNull(db.mediaDao().find("m")?.categoryId)
    }

    @Test fun duplicateLinkDoesNotDuplicateCount() = runBlocking {
        db.mediaDao().insert(MediaEntity("m", "IMAGE", "m.jpg", "Фото", "photo.jpg", "image/jpeg", 1, 1))
        db.organizationDao().insertTag(TagEntity("t", "Природа", "природа"))
        db.organizationDao().addTag(MediaTagEntity("m", "t"))
        db.organizationDao().addTag(MediaTagEntity("m", "t"))
        assertEquals(1, db.organizationDao().tagIds("m").size)
    }
}
