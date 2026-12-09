package com.domenota.arcanum.database

import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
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
    @Test fun tagSortUsesGlobalCountsDatesAndStableUnknownTail()=runBlocking<Unit>{
        val org=db.organizationDao()
        val dao=db.relationsDao()
        org.insertTag(TagEntity("a","Альфа","альфа",20L))
        org.insertTag(TagEntity("b","Бета","бета",10L))
        org.insertTag(TagEntity("z","Я","я",null))
        for(i in 0..3)db.mediaDao().insert(MediaEntity("sort$i","IMAGE","sort$i.jpg","Фото","photo.jpg","image/jpeg",9L,1L))
        org.addTag(MediaTagEntity("sort0","b"));org.addTag(MediaTagEntity("sort1","b"))
        org.addTag(MediaTagEntity("sort2","a"));org.addTag(MediaTagEntity("sort3","b"));db.mediaDao().setTrashed("sort1",50L)
        suspend fun ids(sort:String,reverse:Boolean=false)=dao.tagDirectory("",200,0,false,sort,reverse).first().map{it.id}
        assertEquals(listOf("a","b","z"),ids("NAME"))
        assertEquals(listOf("z","b","a"),ids("NAME",true))
        assertEquals(listOf("a","b","z"),ids("DATE"))
        assertEquals(listOf("b","a","z"),ids("DATE",true))
        assertEquals(listOf("b","a","z"),ids("COUNT"))
        assertEquals(listOf("z","a","b"),ids("COUNT",true))
        assertEquals("z",dao.tagDirectory("",1,0,false,"COUNT",true).first().single().id)
        assertEquals(listOf("z"),dao.tagDirectory("",200,0,true,"DATE").first().map{it.id})
        dao.saveTag("a","Новое имя",emptyList(),emptyList()){true}
        assertEquals(20L,requireNotNull(dao.tag("a")!!.createdAt))
        dao.saveTag("z","Старый тег",emptyList(),emptyList()){true}
        assertNull(dao.tag("z")!!.createdAt)
        dao.saveTag("new","Создан",emptyList(),emptyList()){true}
        assertNotNull(dao.tag("new")!!.createdAt)
    }

    @Test fun peopleSortMatchesTagSortAndPreservesLegacyUnknownDates()=runBlocking<Unit>{
        val dao=db.relationsDao()
        dao.savePerson(PersonEntity("a","Alpha","alpha",createdAt=10L),emptyList(),emptyList()){true}
        dao.savePerson(PersonEntity("b","Beta","beta",createdAt=20L),emptyList(),emptyList()){true}
        dao.savePerson(PersonEntity("z","Zeta","zeta",createdAt=null),emptyList(),emptyList()){true}
        for(i in 0..2)db.mediaDao().insert(MediaEntity("p$i","IMAGE","p$i.bin","Photo","p.jpg","image/jpeg",9L,1L))
        dao.addPerson(MediaPersonEntity("p0","a"));dao.addPerson(MediaPersonEntity("p1","a"));dao.addPerson(MediaPersonEntity("p2","b"))
        suspend fun ids(sort:String,reverse:Boolean=false)=dao.people("",200,0,false,sort,reverse).first().map{it.id}
        assertEquals(listOf("a","b","z"),ids("NAME"))
        assertEquals(listOf("z","b","a"),ids("NAME",true))
        assertEquals(listOf("b","a","z"),ids("DATE"))
        assertEquals(listOf("a","b","z"),ids("DATE",true))
        assertEquals(listOf("a","b","z"),ids("COUNT"))
        assertEquals(listOf("z","b","a"),ids("COUNT",true))
        assertEquals(listOf("z"),dao.people("",200,0,true,"COUNT",true).first().map{it.id})
        dao.savePerson(PersonEntity("z","Zeta2","zeta2"),emptyList(),emptyList()){true}
        assertNull(dao.person("z")!!.createdAt)
    }

    @Test fun previewCandidatesExcludeTrashAndNonVideoAndPageById()=runBlocking<Unit>{
        for(id in listOf("a","b","c","d","e")){
            db.mediaDao().insert(MediaEntity(id,if(id=="d")"IMAGE" else "VIDEO","$id.bin",id,id,"video/mp4",9L,1L,
                sha256=if(id=="e")null else "a".repeat(64),trashedAt=if(id=="c")100L else null))
        }
        assertEquals(listOf("a"),db.mediaDao().previewCandidates(null,1).map{it.id})
        assertEquals(listOf("b"),db.mediaDao().previewCandidates("a",10).map{it.id})
        assertTrue(db.mediaDao().previewCandidates("b",10).isEmpty())
    }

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

    @Test fun renameLinkedTagKeepsIdentityAndSearchIndex() = runBlocking<Unit> {
        installCatalogSearch(db.openHelper.writableDatabase)
        val dao=db.relationsDao()
        dao.saveTag("t","Природа",emptyList(),emptyList()){true}
        for(id in listOf("a","b")){
            db.mediaDao().insert(MediaEntity(id,"IMAGE","$id.bin","Фото","$id.jpg","image/jpeg",100,1))
            db.organizationDao().addTag(MediaTagEntity(id,"t"))
        }
        assertEquals(2,db.mediaDao().libraryCount(LibraryQuery(text="Природа").build(true)))
        dao.saveTag("t","Пейзаж",emptyList(),emptyList()){true}
        assertEquals("Пейзаж",dao.tag("t")?.name)
        assertEquals(2,db.mediaDao().libraryCount(LibraryQuery(text="Пейзаж").build(true)))
        assertEquals(0,db.mediaDao().libraryCount(LibraryQuery(text="Природа").build(true)))
        assertEquals(2,db.mediaDao().libraryCount(LibraryQuery(tagId="t").build(true)))
        assertTrue(runCatching{dao.saveTag("t","Запрещено",emptyList(),emptyList()){false}}.isFailure)
        assertEquals("Пейзаж",dao.tag("t")?.name)
    }

    @Test fun calendarRespectsScopeAndFindsClosestAvailableDate() = runBlocking<Unit> {
        db.mediaDao().insert(MediaEntity("a","IMAGE","a.bin","Фото","a.jpg","image/jpeg",10,1000))
        db.mediaDao().insert(MediaEntity("b","IMAGE","b.bin","Фото","b.jpg","image/jpeg",10,3000))
        db.mediaDao().insert(MediaEntity("c","VIDEO","c.bin","Видео","c.mp4","video/mp4",10,2000))
        val query=LibraryQuery(kind=LibraryKind.IMAGE)
        assertEquals("a",db.mediaDao().libraryRows(query.dateBoundary(true)).single().id)
        assertEquals("b",db.mediaDao().libraryRows(query.dateBoundary(false)).single().id)
        assertEquals("b",db.mediaDao().libraryRows(query.nearestDate(2000,3000)).single().id)
    }
}
