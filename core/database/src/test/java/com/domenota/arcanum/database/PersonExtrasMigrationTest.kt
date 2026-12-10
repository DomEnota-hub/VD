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

/** Exact additive schema boundary: construct the v9 shape by removing only
 * the two v10 tables and their trigger from the generated Room schema. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PersonExtrasMigrationTest {
    @Test fun upgradeFromNineRetainsExistingPeopleMediaTagsAndLinks()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="person-extras-migration.db"
        context.deleteDatabase(name)
        try{
            val initial=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                initial.mediaDao().insert(MediaEntity("m","VIDEO","m.bin","Video","m.mp4","video/mp4",9L,1L))
                initial.organizationDao().insertTag(TagEntity("t","Tag","tag"))
                initial.relationsDao().savePerson(PersonEntity("p","Person","person"),emptyList(),emptyList()){true}
                initial.relationsDao().addPerson(MediaPersonEntity("m","p"))
                initial.organizationDao().addTag(MediaTagEntity("m","t"))
                val sql=initial.openHelper.writableDatabase
                sql.execSQL("DROP TRIGGER IF EXISTS person_auto_tags_on_link")
                sql.execSQL("DROP TABLE pdf_page_crops")
                sql.execSQL("DROP TABLE pdf_hidden_pages")
                sql.execSQL("DROP TABLE person_auto_tags")
                sql.execSQL("DROP TABLE person_sources")
                sql.version=9
            }finally{initial.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name)
                .addMigrations(MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try{
                assertEquals(listOf("p"),upgraded.relationsDao().materialPeople("m").map{it.id})
                assertEquals(listOf("t"),upgraded.organizationDao().tagIds("m"))
                assertEquals(9L,upgraded.mediaDao().find("m")?.sizeBytes)
                assertTrue(upgraded.personExtrasDao().autoTagIds("p").isEmpty())
                upgraded.personExtrasDao().saveAutoTags("p",emptySet(),setOf("t"),false){true}
                upgraded.mediaDao().insert(MediaEntity("n","IMAGE","n.bin","Photo","n.jpg","image/jpeg",9L,1L))
                upgraded.relationsDao().addPerson(MediaPersonEntity("n","p"))
                assertEquals(listOf("t"),upgraded.organizationDao().tagIds("n"))
                upgraded.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use{assertFalse(it.moveToFirst())}
            }finally{upgraded.close()}
        }finally{context.deleteDatabase(name)}
    }
}
