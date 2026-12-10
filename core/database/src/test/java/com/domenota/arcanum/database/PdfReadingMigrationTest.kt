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
class PdfReadingMigrationTest {
    @Test fun migrateAndPreserveReadingEditsWithoutChangingOriginalMedia()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="pdf-reading-migration.db"
        context.deleteDatabase(name)
        try{
            val initial=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            val media=MediaEntity("pdf","PDF","pdf.bin","Document","doc.pdf","application/pdf",42L,1L)
            try{
                initial.mediaDao().insert(media)
                initial.openHelper.writableDatabase.execSQL("DROP TABLE pdf_page_crops")
                initial.openHelper.writableDatabase.execSQL("DROP TABLE pdf_hidden_pages")
                initial.openHelper.writableDatabase.version=10
            }finally{initial.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try{
                val dao=upgraded.pdfReadingDao()
                assertEquals(media,upgraded.mediaDao().find("pdf"))
                assertTrue(dao.hiddenPages("pdf",5){true}.isEmpty())
                dao.saveHiddenPages("pdf",5,setOf(1,3)){true}
                assertEquals(setOf(1,3),dao.hiddenPages("pdf",5){true})
                assertTrue(runCatching{dao.saveHiddenPages("pdf",5,(0..4).toSet()){true}}.isFailure)
                assertTrue(runCatching{dao.saveHiddenPages("pdf",5,setOf(2)){false}}.isFailure)
                assertEquals(setOf(1,3),dao.hiddenPages("pdf",5){true})
                dao.saveHiddenPages("pdf",5,setOf(3)){true}
                assertEquals(setOf(3),dao.hiddenPages("pdf",5){true})
                assertEquals(media,upgraded.mediaDao().find("pdf"))
                val crop1=PdfPageCropEntity("pdf",1,.1f,.2f,.9f,.8f)
                val crop2=PdfPageCropEntity("pdf",2,.2f,0f,.9f,1f)
                dao.savePageCrops("pdf",5,listOf(crop1,crop2)){true}
                dao.savePageCrops("pdf",5,listOf(PdfPageCropEntity("pdf",1,0f,0f,1f,1f))){true}
                assertEquals(listOf(crop2),dao.pageCrops("pdf",5){true})
                assertTrue(runCatching{dao.savePageCrops("pdf",5,listOf(crop1)){false}}.isFailure)
                assertEquals(1,upgraded.mediaDao().updatePdfCover("pdf",null,42L,0L,"2:0.0:1.0:0.0:1.0"))
                assertEquals(0,upgraded.mediaDao().updatePdfCover("pdf",null,42L,0L,null))
                assertEquals(media.copy(pdfCoverSpec="2:0.0:1.0:0.0:1.0",coverRevision=1),upgraded.mediaDao().find("pdf"))
                upgraded.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use{assertFalse(it.moveToFirst())}
            }finally{upgraded.close()}
            val reopened=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                assertEquals(setOf(3),reopened.pdfReadingDao().hiddenPages("pdf",5){true})
                assertEquals(listOf(2),reopened.pdfReadingDao().pageCrops("pdf",5){true}.map{it.page})
                assertEquals("2:0.0:1.0:0.0:1.0",reopened.mediaDao().find("pdf")!!.pdfCoverSpec)
                reopened.pdfReadingDao().saveHiddenPages("pdf",5,emptySet()){true}
                assertTrue(reopened.pdfReadingDao().hiddenPages("pdf",5){true}.isEmpty())
            }finally{reopened.close()}
        }finally{context.deleteDatabase(name)}
    }
}
