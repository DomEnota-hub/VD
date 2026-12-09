package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PdfRewriteDaoTest {
    @Test fun remapsExistingReferencesWithoutReplacingMaterialOrTags()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),CatalogDatabase::class.java).build()
        try {
            val original=MediaEntity("doc","PDF","doc.bin","Title","doc.pdf","application/pdf",100,1,
                description="Notes",sha256="a".repeat(64),pageCount=4,favorite=true,
                pdfCoverSpec="2:0.0:1.0:0.0:1.0")
            db.mediaDao().insert(original)
            db.organizationDao().insertTag(TagEntity("tag","Tag","tag"))
            db.organizationDao().addTag(MediaTagEntity("doc","tag"))
            db.annotationDao().saveBookmark(PdfBookmarkEntity("b","doc","Bookmark",2),4){true}
            db.annotationDao().addBookmarkTag(BookmarkTagEntity("b","tag"))
            db.annotationDao().savePdfPosition("doc",1,4,.5f,2f,10,{true},.1f,.2f)
            db.pdfReadingDao().saveHiddenPages("doc",4,setOf(0)){true}
            db.pdfReadingDao().savePageCrops("doc",4,listOf(PdfPageCropEntity("doc",2,.1f,.1f,.9f,.9f))){true}
            val edit=PdfCatalogRewrite("doc","a".repeat(64),100,4,"b".repeat(64),80,3,listOf(2,-1,0,1))
            var installed=0
            db.pdfRewriteDao().commit(edit,30,{true}){installed++}
            assertEquals(1,installed)
            assertEquals(original.copy(sha256="b".repeat(64),sizeBytes=80,pageCount=3,
                coverRevision=1,pdfCoverSpec="0:0.0:1.0:0.0:1.0"),db.mediaDao().find("doc"))
            assertEquals(listOf("tag"),db.organizationDao().tagIds("doc"))
            assertEquals(listOf("tag"),db.annotationDao().bookmarkTagIds("b"))
            assertEquals(0,db.annotationDao().bookmark("b")!!.page)
            assertEquals(0,db.annotationDao().viewState("doc")!!.pdfPage)
            assertEquals(0f,db.annotationDao().viewState("doc")!!.pdfOffset,0f)
            assertEquals(2f,db.annotationDao().viewState("doc")!!.pdfZoom,0f)
            assertEquals(setOf(2),db.pdfReadingDao().hiddenPages("doc",3){true})
            assertEquals(0,db.pdfReadingDao().pageCrops("doc",3){true}.single().page)
        }finally{db.close()}
    }
    @Test fun removedBookmarksBlockInstallAndFailedInstallRollsBack()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),CatalogDatabase::class.java).build()
        try {
            val original=MediaEntity("doc","PDF","doc.bin","Title","doc.pdf","application/pdf",100,1,
                sha256="a".repeat(64),pageCount=2)
            db.mediaDao().insert(original)
            db.annotationDao().saveBookmark(PdfBookmarkEntity("b","doc","Bookmark",0),2){true}
            val edit=PdfCatalogRewrite("doc","a".repeat(64),100,2,"b".repeat(64),80,1,listOf(-1,0))
            var installed=false
            assertTrue(runCatching{db.pdfRewriteDao().commit(edit,30,{true}){installed=true}}.isFailure)
            assertFalse(installed)
            val keep=edit.copy(pageMap=listOf(0,-1))
            assertTrue(runCatching{db.pdfRewriteDao().commit(keep,30,{true}){error("swap failed")}}.isFailure)
            assertEquals(original,db.mediaDao().find("doc"))
            assertEquals(0,db.annotationDao().bookmark("b")!!.page)
        }finally{db.close()}
    }
    @Test fun extractionCopiesOnlySelectedPageMetadataAndPreservesOriginal()=runBlocking<Unit> {
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),CatalogDatabase::class.java).build()
        try {
            val original=MediaEntity("doc","PDF","doc.bin","Title","doc.pdf","application/pdf",100,1,
                description="Notes",sha256="a".repeat(64),pageCount=3,favorite=true,
                pdfCoverSpec="2:0.0:1.0:0.0:1.0")
            db.mediaDao().insert(original)
            db.organizationDao().insertTag(TagEntity("tag","Tag","tag"))
            db.organizationDao().addTag(MediaTagEntity("doc","tag"))
            db.annotationDao().saveBookmark(PdfBookmarkEntity("keep","doc","Keep",2),3){true}
            db.annotationDao().addBookmarkTag(BookmarkTagEntity("keep","tag"))
            db.annotationDao().saveBookmark(PdfBookmarkEntity("omit","doc","Omit",0),3){true}
            db.annotationDao().savePdfPosition("doc",2,3,.5f,2f,10,{true},.1f,.2f)
            db.annotationDao().setWatched("doc",true){true}
            db.pdfReadingDao().savePageCrops("doc",3,listOf(PdfPageCropEntity("doc",2,.1f,.1f,.9f,.9f))){true}
            val oldView=db.annotationDao().viewState("doc")
            val request=PdfCatalogCopy("doc","a".repeat(64),100,3,"copy","b".repeat(64),80,listOf(-1,1,0),"Extract")
            var installed=0
            db.pdfRewriteDao().createCopy(request,30,{true}){installed++}
            assertEquals(1,installed)
            assertEquals(original,db.mediaDao().find("doc"))
            assertEquals(oldView,db.annotationDao().viewState("doc"))
            val copy=db.mediaDao().find("copy")!!
            assertEquals("copy.bin",copy.storageName)
            assertEquals("Extract",copy.title)
            assertEquals(2,copy.pageCount)
            assertEquals("0:0.0:1.0:0.0:1.0",copy.pdfCoverSpec)
            assertEquals(listOf("tag"),db.organizationDao().tagIds("copy"))
            val mark=db.annotationDao().bookmarks("copy").first().single()
            assertNotEquals("keep",mark.id)
            assertEquals("Keep",mark.name)
            assertEquals(0,mark.page)
            assertEquals(listOf("tag"),db.annotationDao().bookmarkTagIds(mark.id))
            assertEquals(2,db.annotationDao().bookmarks("doc").first().size)
            assertEquals(0,db.pdfReadingDao().pageCrops("copy",2){true}.single().page)
            val view=db.annotationDao().viewState("copy")!!
            assertEquals(0,view.pdfPage)
            assertFalse(view.watched)
            assertEquals(2f,view.pdfZoom,0f)
        }finally{db.close()}
    }

}
