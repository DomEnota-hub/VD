package com.domenota.arcanum.database
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PdfPresentationMigrationTest {
    @Test fun oldReadingPositionSurvivesNewOverrides()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="pdf-presentation-12-13.db";context.deleteDatabase(name)
        val media=MediaEntity("pdf","PDF","pdf.bin","Document","doc.pdf","application/pdf",42L,1L)
        try{
            val initial=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                initial.mediaDao().insert(media)
                initial.annotationDao().savePdfPosition("pdf",3,10,.4f,2f,10L,{true},.2f,.3f)
                initial.pdfReadingDao().saveHiddenPages("pdf",10,setOf(1)){true}
                initial.pdfReadingDao().savePageCrops("pdf",10,listOf(PdfPageCropEntity("pdf",2,.1f,0f,.9f,1f))){true}
                val sql=initial.openHelper.writableDatabase
                sql.execSQL("CREATE TABLE old_view_states (mediaId TEXT NOT NULL PRIMARY KEY,watched INTEGER NOT NULL,viewedMillis INTEGER NOT NULL,lastViewedAt INTEGER NOT NULL,modifiedAt INTEGER NOT NULL,pdfPage INTEGER NOT NULL,pdfOffset REAL NOT NULL,pdfZoom REAL NOT NULL,pdfPanX REAL NOT NULL,pdfPanY REAL NOT NULL,FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                sql.execSQL("INSERT INTO old_view_states SELECT mediaId,watched,viewedMillis,lastViewedAt,modifiedAt,pdfPage,pdfOffset,pdfZoom,pdfPanX,pdfPanY FROM view_states")
                sql.execSQL("DROP TABLE view_states")
                sql.execSQL("ALTER TABLE old_view_states RENAME TO view_states")
                sql.version=12
            }finally{initial.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try{
                val dao=upgraded.annotationDao();val before=requireNotNull(dao.viewState("pdf"))
                assertEquals(3,before.pdfPage);assertEquals(2f,before.pdfZoom,0f);assertNull(before.pdfPresentation)
                assertEquals(.2f,before.pdfPanX,0f)
                val display=PdfDocumentPresentation(true,true,90,true)
                dao.savePdfPosition("pdf",4,10,.5f,3f,20L,{true},.4f,.5f,display)
                assertEquals(display,PdfDocumentPresentation.decode(dao.viewState("pdf")?.pdfPresentation))
                dao.savePdfPosition("pdf",5,10,.6f,1f,30L,{true},0f,0f,null,false)
                assertEquals(3f,dao.viewState("pdf")!!.pdfZoom,0f);assertEquals(5,dao.viewState("pdf")!!.pdfPage)
                assertEquals(display,PdfDocumentPresentation.decode(dao.viewState("pdf")?.pdfPresentation))
                assertEquals(media,upgraded.mediaDao().find("pdf"))
                assertEquals(setOf(1),upgraded.pdfReadingDao().hiddenPages("pdf",10){true})
                assertEquals(listOf(2),upgraded.pdfReadingDao().pageCrops("pdf",10){true}.map{it.page})
                assertTrue(runCatching{dao.savePdfPosition("pdf",0,10,0f,1f,0L,{false},presentation=PdfDocumentPresentation())}.isFailure)
            }finally{upgraded.close()}
        }finally{context.deleteDatabase(name)}
    }
}
