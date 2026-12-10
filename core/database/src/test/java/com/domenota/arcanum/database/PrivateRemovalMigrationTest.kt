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
class PrivateRemovalMigrationTest {
    @Test fun exactCompilerV4UpgradePreservesExportHistoryAfterCatalogRemoval()=runBlocking<Unit> {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="private-removal-migration.db"
        context.deleteDatabase(name)
        try {
            val schema=File(requireNotNull(System.getProperty("arcanum.schemaDir")),
                "com.domenota.arcanum.database.CatalogDatabase/4.json")
            val database=JSONObject(schema.readText()).getJSONObject("database")
            assertEquals(4,database.getInt("version"))
            assertEquals("78980a24486c652acd674406c76cb836",database.getString("identityHash"))
            val hash="a".repeat(64)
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
                    VALUES ('m','VIDEO','m.bin','Видео','m.mp4','video/mp4',5000000000,1,'',?,0,0,10)""",arrayOf(hash))
                old.execSQL("INSERT INTO export_batches VALUES ('b','content://fixture/tree','COPY','ORIGINAL','FLAT',1,'FINISHED')")
                old.execSQL("""INSERT INTO export_items VALUES ('e','b','m',0,'m.mp4','COPIED','content://fixture/final',5000000000,?,5000000000,NULL)""",arrayOf(hash))
                assertTrue(runCatching {old.execSQL("DELETE FROM media WHERE id='m'")}.isFailure)
                old.version=4
            }
            val migrated=Room.databaseBuilder(context,CatalogDatabase::class.java,name)
                .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try {
                val exports=migrated.exportDao()
                assertEquals("KEEP_BOTH",exports.batch("b")?.conflictPolicy)
                val before=requireNotNull(exports.item("e"))
                assertNull(before.backupUri)
                assertEquals(5_000_000_000L,before.verifiedSize)
                assertEquals(hash,before.verifiedSha256)
                val journal=migrated.privateRemovalDao()
                val intent=journal.preparePurge("m",10,11){true}
                assertTrue(journal.finish(intent){true}) // persistence test; no files are removed
                assertNull(migrated.mediaDao().find("m"))
                assertEquals(before,exports.item("e"))
                assertEquals("DONE",journal.find("m")?.state)
                val sql=migrated.openHelper.writableDatabase
                sql.query("PRAGMA foreign_key_check").use {assertFalse(it.moveToFirst())}
                sql.query("PRAGMA integrity_check").use {assertTrue(it.moveToFirst());assertEquals("ok",it.getString(0))}
            } finally {migrated.close()}
        } finally {context.deleteDatabase(name)}
    }
}
