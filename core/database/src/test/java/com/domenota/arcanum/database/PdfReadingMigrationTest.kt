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
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_10_11, MIGRATION_11_12).build()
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
                upgraded.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use{assertFalse(it.moveToFirst())}
            }finally{upgraded.close()}
            val reopened=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                assertEquals(setOf(3),reopened.pdfReadingDao().hiddenPages("pdf",5){true})
                reopened.pdfReadingDao().saveHiddenPages("pdf",5,emptySet()){true}
                assertTrue(reopened.pdfReadingDao().hiddenPages("pdf",5){true}.isEmpty())
            }finally{reopened.close()}
        }finally{context.deleteDatabase(name)}
    }
}
