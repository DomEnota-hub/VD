package com.domenota.arcanum.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class WarningTagMigrationTest {
    @Test fun upgradingExactV16PreservesRegularTagsAndLinks() = runBlocking<Unit> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "warning-tag-migration.db"
        context.deleteDatabase(name)
        try {
            val path = File(requireNotNull(System.getProperty("arcanum.schemaDir")),
                "com.domenota.arcanum.database.CatalogDatabase/16.json")
            val schema = JSONObject(path.readText()).getJSONObject("database")
            assertEquals(16, schema.getInt("version"))
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) for (j in 0 until indices.length()) {
                        old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
                old.execSQL("""INSERT INTO media
                    (id,kind,storageName,title,originalName,mimeType,sizeBytes,addedAt,description,favorite,positionMs)
                    VALUES ('episode','VIDEO','episode.bin','Episode','episode.mp4','video/mp4',1,1,'',0,0)""")
                old.execSQL("INSERT INTO tags(id,name,normalizedName,createdAt) VALUES('old','Legacy','legacy',7)")
                old.execSQL("INSERT INTO media_tags(mediaId,tagId) VALUES('episode','old')")
                old.execSQL("INSERT INTO tag_aliases(tagId,normalizedName,name) VALUES('old','alias','Alias')")
                old.execSQL("INSERT INTO people(id,name,normalizedName,description) VALUES('actor','Actor','actor','')")
                old.execSQL("INSERT INTO person_auto_tags(personId,tagId) VALUES('actor','old')")
                old.version = 16
            }

            val upgraded = Room.databaseBuilder(context, CatalogDatabase::class.java, name).build()
            try {
                val relations = upgraded.relationsDao()
                val legacy = requireNotNull(relations.tag("old"))
                assertEquals(17, upgraded.openHelper.readableDatabase.version)
                assertFalse(legacy.warning)
                assertEquals(7L, legacy.createdAt)
                assertEquals(listOf("old"), upgraded.organizationDao().tagIds("episode"))
                assertEquals(listOf("Alias"), relations.tagAliases("old").map { it.name })
                assertEquals(listOf("old"), upgraded.personExtrasDao().autoTags("actor").first())
                val warnings = upgraded.mediaDao().observeMaterialWarningTags(setOf("episode"))
                assertTrue(warnings.first().isEmpty())

                relations.saveTag("old", "Legacy", emptyList(), emptyList(), warning = true) { true }
                relations.saveTag("old", "Renamed", emptyList(), emptyList()) { true }
                assertEquals(listOf(MaterialWarningTag("episode", "old", "Renamed")), warnings.first())
                relations.deleteDirectory("TAG", "old") { true }
                assertTrue(warnings.first().isEmpty())
                assertTrue(upgraded.organizationDao().tagIds("episode").isEmpty())
                assertNotNull(upgraded.mediaDao().find("episode"))
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
