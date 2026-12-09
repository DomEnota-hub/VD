package com.domenota.arcanum.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
@Config(sdk = [26,35])
class LibraryQueryTest {
    private lateinit var db: CatalogDatabase
    private val dao get() = db.mediaDao()
    @Before fun init() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java).build()
    }
    @After fun close() = db.close()
    private fun item(id: String, kind: String = "VIDEO") =
        MediaEntity(id, kind, "$id.bin", id, "$id.mp4", "video/mp4", 5_000_000_000L, 1)
    private suspend fun count(query: LibraryQuery) = dao.libraryCount(query.build(count = true))

    @Test fun activeFavoriteContinueAndTrashScopesAreDistinct() = runBlocking<Unit> {
        dao.insert(item("active"))
        dao.insert(item("favorite").copy(favorite = true, positionMs = 5))
        dao.insert(item("trash").copy(favorite = true, trashedAt = 10, positionMs = 5))
        dao.insert(item("photo", "IMAGE").copy(positionMs = 5))
        assertEquals(3, count(LibraryQuery()))
        assertEquals(1, count(LibraryQuery(scope = LibraryScope.FAVORITES)))
        assertEquals(1, count(LibraryQuery(scope = LibraryScope.CONTINUE)))
        assertEquals(1, count(LibraryQuery(scope = LibraryScope.TRASH)))
        assertEquals(1, count(LibraryQuery(kind = LibraryKind.IMAGE)))
        assertEquals(0, dao.setActiveFavorite("trash", false))
        assertTrue(dao.find("trash")!!.favorite)
    }

    @Test fun dismissContinuePreservesMediaTagsBookmarksAndProgress()=runBlocking<Unit>{
        val org=db.organizationDao()
        val resume=LibraryQuery(scope=LibraryScope.CONTINUE)
        dao.insert(item("video").copy(positionMs=250,durationMs=1000))
        dao.insert(item("pdf","PDF").copy(favorite=true))
        dao.insert(item("trash").copy(positionMs=250,trashedAt=10))
        org.insertTag(TagEntity("tag","Tag","tag"));org.addTag(MediaTagEntity("pdf","tag"))
        db.annotationDao().savePdfPosition("pdf",2,4,.5f,1f,20,{true})
        db.annotationDao().saveBookmark(PdfBookmarkEntity("bookmark","pdf","Saved",2),4){true}
        assertEquals(2,count(resume))
        assertEquals(1,dao.setContinueHidden("video",true))
        assertEquals(1,count(resume))
        assertEquals(250L,dao.find("video")!!.positionMs)
        assertEquals(2,count(resume.copy(includeHiddenContinue=true)))
        assertEquals(1,dao.clearContinueList())
        assertEquals(0,count(resume))
        assertEquals(2,count(LibraryQuery()))
        assertEquals(listOf("tag"),org.tagIds("pdf"))
        assertEquals(2,db.annotationDao().bookmark("bookmark")!!.page)
        assertEquals(2,db.annotationDao().viewState("pdf")!!.pdfPage)
        assertTrue(dao.find("pdf")!!.favorite)
        assertFalse(dao.find("trash")!!.continueHidden)
        assertEquals(1,dao.setContinueHidden("pdf",false))
        assertEquals(1,count(resume))
    }

    @Test fun seriesSeasonOrderIncludesEpisodeAndMatchesKeysetNavigation() = runBlocking<Unit> {
        val relations=db.relationsDao()
        relations.saveCollection(CollectionEntity("series","Series",kind="SERIES")){true}
        listOf("z","a","b","u").forEach {dao.insert(item(it))}
        relations.applyEpisodeNumbering("series",listOf("z","a"),1,1,"",2,false){true}
        relations.applyEpisodeNumbering("series",listOf("b"),2,1,"",2,false){true}
        relations.addCollection(MediaCollectionEntity("u","series"))
        val query=LibraryQuery(collectionId="series",sort=LibrarySort.SEASON)
        assertEquals(listOf("z","a","b","u"),dao.libraryRows(query.page(20,0)).map {it.id})
        assertEquals("a",dao.libraryRows(query.neighbor(LibraryCursor("z",seriesOrderKey(1,1)),1)).single().id)
        assertEquals("a",dao.libraryRows(query.neighbor(LibraryCursor("b",seriesOrderKey(2,1)),-1)).single().id)
        assertEquals(2,dao.libraryCount(query.preceding(LibraryCursor("b",seriesOrderKey(2,1)))))
        assertTrue(runCatching {relations.applyEpisodeNumbering("series",listOf("b"),1,1,"",2,false){true}}.isFailure)
        relations.applyEpisodeNumbering("series",listOf("b"),2,1,"Эпизод ",3,true){true}
        assertEquals("Эпизод 001",dao.find("b")?.title)
        assertEquals("b.mp4",dao.find("b")?.originalName)
    }

    @Test fun seasonFilterAndVisualOnlyPreserveLegacyPdfLinks() = runBlocking<Unit> {
        val relations=db.relationsDao()
        relations.saveCollection(CollectionEntity("series","Series",kind="SERIES")){true}
        dao.insert(item("a"));dao.insert(item("b"));dao.insert(item("pdf","PDF"))
        relations.applyEpisodeNumbering("series",listOf("a"),1,1,"",2,false){true}
        relations.applyEpisodeNumbering("series",listOf("b"),2,1,"",2,false){true}
        relations.addCollection(MediaCollectionEntity("pdf","series"))
        assertEquals(listOf("b"),dao.libraryRows(LibraryQuery(collectionId="series",seasonNumber=2,visualOnly=true).page(20,0)).map{it.id})
        assertEquals(2,count(LibraryQuery(collectionId="series",visualOnly=true)))
        assertEquals(3,count(LibraryQuery(collectionId="series")))
        assertNotNull(dao.find("pdf"))
        assertEquals(listOf(1,2),relations.seriesSeasonNumbers("series").first())
    }

    @Test fun coverMustBeActiveMemberAndFallsBackWithoutDeletingAnything() = runBlocking<Unit> {
        val relations=db.relationsDao()
        relations.saveCollection(CollectionEntity("c","Collection")){true}
        dao.insert(item("a","IMAGE"));dao.insert(item("b"));dao.insert(item("outside","IMAGE"));dao.insert(item("pdf","PDF"))
        relations.addCollection(MediaCollectionEntity("a","c"))
        relations.addCollection(MediaCollectionEntity("b","c"))
        relations.addCollection(MediaCollectionEntity("pdf","c"))
        assertEquals("a",relations.collectionCover("c").first()?.id)
        relations.setCollectionCover("c","b"){true}
        assertEquals("b",relations.collectionCover("c").first()?.id)
        assertTrue(runCatching{relations.setCollectionCover("c","outside"){true}}.isFailure)
        assertTrue(runCatching{relations.setCollectionCover("c","pdf"){true}}.isFailure)
        db.trashDao().moveToTrash(listOf("b"),10)
        assertEquals("a",relations.collectionCover("c").first()?.id)
        assertNotNull(dao.find("b"))
        assertEquals("b",relations.collection("c")?.coverMediaId)
    }

    @Test fun literalWildcardsAndQuotesAreBoundRatherThanInterpreted() = runBlocking<Unit> {
        dao.insert(item("percent").copy(title = "a%_!b"))
        dao.insert(item("ordinary").copy(title = "axxxb"))
        assertEquals(1, count(LibraryQuery(text = "%_!")))
        assertEquals(0, count(LibraryQuery(text = "' OR 1=1 --")))
    }

    @Test fun tagsAndCategoriesMatchWithoutDuplicatingMaterials() = runBlocking<Unit> {
        val org = db.organizationDao()
        org.insertCategory(CategoryEntity("c","Archive"))
        org.insertTag(TagEntity("t","ArchiveTag","archivetag"))
        org.insertTag(TagEntity("u","ArchiveTwo","archivetwo"))
        dao.insert(item("a").copy(categoryId = "c"))
        org.addTag(MediaTagEntity("a","t"))
        org.addTag(MediaTagEntity("a","u"))
        assertEquals(1, count(LibraryQuery(text = "archive")))
        db.trashDao().moveToTrash(listOf("a"), 10)
        assertEquals(0, count(LibraryQuery(text = "archive")))
        assertEquals(1, count(LibraryQuery(scope = LibraryScope.TRASH, text = "archive")))
    }
}
