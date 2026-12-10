package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class CycleMigrationTest {
    @Test fun v5PreservesSeasonZeroAndExistingMembershipAndCreatesSequence()=runBlocking<Unit> {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="cycle-migration.db"
        context.deleteDatabase(name)
        try {
            val schema=File(requireNotNull(System.getProperty("arcanum.schemaDir")),
                "com.domenota.arcanum.database.CatalogDatabase/5.json")
            val database=JSONObject(schema.readText()).getJSONObject("database")
            assertEquals(5,database.getInt("version"))
            context.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use {old->
                old.setForeignKeyConstraintsEnabled(true)
                val entities=database.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    val table=entity.getString("tableName")
                    old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}",table))
                    val indices=entity.optJSONArray("indices")
                    if(indices!=null)for(j in 0 until indices.length())
                        old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}",table))
                }
                val setup=database.getJSONArray("setupQueries")
                for(i in 0 until setup.length())old.execSQL(setup.getString(i))
                old.execSQL("""INSERT INTO media (id,kind,storageName,title,originalName,mimeType,sizeBytes,addedAt,description,sha256,favorite,positionMs,trashedAt)
                    VALUES ('m','VIDEO','m.bin','Видео','m.mp4','video/mp4',100,1,'',?,0,0,NULL)""",arrayOf("a".repeat(64)))
                old.execSQL("INSERT INTO collections (id,name,kind,description,sortOrder,normalizedName) VALUES ('old','Старый','SERIES','',0,'старый')")
                old.execSQL("INSERT INTO media_collections (mediaId,collectionId,ordinal,season,episode) VALUES ('m','old',0,0,3)")
                old.version=5
            }
            val migrated=Room.databaseBuilder(context,CatalogDatabase::class.java,name)
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try {
                val dao=migrated.relationsDao()
                assertEquals("SEASONS",dao.collection("old")?.cycleLayout)
                val retained=requireNotNull(migrated.mediaDao().find("m"))
                assertNull(retained.coverTimeMs);assertEquals(0L,retained.coverRevision);assertNull(retained.previewPlan)
                assertEquals(100L,retained.sizeBytes)
                assertEquals(MediaCollectionEntity("m","old",0,0,3),dao.memberships("m").single())
                assertEquals("new",dao.createOrSelectCycle("new","Фильмы","SEQUENCE"){true})
                assertEquals("SEQUENCE",dao.collection("new")?.cycleLayout)
                assertEquals("new",dao.createOrSelectCycle("another","Фильмы","SEASONS"){true})
                assertNull(dao.collection("another"))
                assertTrue(runCatching{dao.createOrSelectCycle("blocked","Другой","SEQUENCE"){false}}.isFailure)
                assertNull(dao.collection("blocked"))
                migrated.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use {assertFalse(it.moveToFirst())}
            }finally{migrated.close()}
        }finally{context.deleteDatabase(name)}
    }
}
