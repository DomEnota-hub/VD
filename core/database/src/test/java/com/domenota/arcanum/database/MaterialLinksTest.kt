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
class MaterialLinksTest{
    @Test fun batchLinkSurvivesReplayAndOnlyAttachesToNewlyCommittedRows()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()
        try{
            val dao=db.importDao()
            val batch=ImportBatchEntity("batch","COPY",1)
            val rows=listOf(ImportItemEntity("one","batch",0,"content://test/one","one.mp4","video/mp4","VIDEO",9),
                ImportItemEntity("two","batch",1,"content://test/two","two.mp4","video/mp4","VIDEO",9))
            val url="https://example.org/source"
            dao.enqueueOnceWithLink(batch,rows,url)
            dao.enqueueOnceWithLink(batch,rows,url)
            assertTrue(runCatching{dao.enqueueOnceWithLink(batch,rows,"https://example.org/other")}.isFailure)
            assertNull(db.materialLinks().find("one"))
            dao.claimNext("batch");dao.markVerified("one",9,"a".repeat(64));dao.commitVerified("one",2);dao.finishCopy("one")
            assertEquals(url,db.materialLinks().find("one"))
            dao.claimNext("batch");dao.markVerified("two",9,"a".repeat(64));dao.markDuplicatePending("two","DUPLICATE_ACTIVE")
            dao.commitKeepBoth(requireNotNull(dao.item("two")),3)
            assertEquals(url,db.materialLinks().find("two"))
            db.materialLinks().save("one","https://example.org/new"){true}
            assertEquals("https://example.org/new",db.materialLinks().find("one"))
            assertEquals(url,db.materialLinks().find("two"))
            db.materialLinks().save("one","file:///secret"){true}
            assertEquals("file:///secret",db.materialLinks().find("one"))
            assertNull(materialSourceOpenUrl("file:///secret"))
            assertTrue(runCatching{db.materialLinks().save("one",""){false}}.isFailure)
            db.materialLinks().save("one",""){true}
            assertNull(db.materialLinks().find("one"))
            val missing=LibraryQuery(organizationIssue=OrganizationIssue.INCOMPLETE)
            assertEquals(0,db.mediaDao().libraryCount(missing.build(true)))
            db.mediaDao().insert(MediaEntity("blank","PDF","blank.bin"," ","blank.pdf","application/pdf",3,1))
            assertEquals(listOf("blank"),db.mediaDao().libraryRows(missing.build()).map{it.id})
        }finally{db.close()}
    }

    @Test fun replaceExistingIsAtomicAndUndoDoesNotOverwriteLaterEdits() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), CatalogDatabase::class.java,
        ).build()
        try {
            val dao = db.materialLinks()
            for (id in listOf("one", "two", "collision", "empty")) {
                db.mediaDao().insert(MediaEntity(id, "VIDEO", "$id.bin", id, "$id.mp4", "video/mp4", 10, 1))
            }
            val rule = MaterialUrlReplacement("old.example", replacement = "new.example")
            val changes = listOf("one", "two").map { id ->
                val old = "https://old.example/media/$id?id=$id#position"
                dao.save(id, old) { true }
                MaterialUrlChange(id, old, requireNotNull(rule.replace(old)))
            }
            dao.save("collision", changes.last().after) { true }
            assertTrue(runCatching { dao.replaceExisting(changes, rule, null, "ALL") { true } }.isFailure)
            assertEquals(changes.first().before, dao.find("one"))
            dao.save("collision", "https://other.example/media/two") { true }
            dao.replaceExisting(changes, rule, null, "ALL") { true }
            assertNull(dao.find("empty"))
            assertEquals("https://other.example/media/two", dao.find("collision"))
            dao.undoReplacement(changes) { true }
            assertEquals(changes.last().before, dao.find("two"))
            dao.replaceExisting(changes, rule, null, "ALL") { true }
            dao.save("two", "https://other.example/manual") { true }
            assertTrue(runCatching { dao.undoReplacement(changes) { true } }.isFailure)
            assertEquals(changes.first().after, dao.find("one"))
            assertEquals("https://other.example/manual", dao.find("two"))
        } finally {
            db.close()
        }
    }

    @Test fun upgrade15RetainsLegacyRulesAndLinks()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="link-rules-15-upgrade.db"
        context.deleteDatabase(name)
        try{
            val row=MediaEntity("old","VIDEO","old.bin","49824","49824.mp4","video/mp4",10,1)
            val old=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                old.mediaDao().insert(row)
                old.materialLinks().save("old","https://example.org/old"){true}
                val sql=old.openHelper.writableDatabase
                sql.execSQL("DROP TABLE material_link_rules")
                MIGRATION_14_15.migrate(sql)
                sql.execSQL("INSERT INTO material_link_rules(id,name,template,matchMode,digits,minDigits,maxDigits,letters,minLetters,maxLetters,symbols,allowedSymbols,minLength,maxLength,containsText,prefix,suffix,caseSensitive) VALUES('rule','Old','https://example.org/{id}','ALL','YES',4,5,'NO',NULL,NULL,'NO','_-',NULL,NULL,'','','',0)")
                sql.version=15
            }finally{old.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_15_16).build()
            try{
                assertEquals(row,upgraded.mediaDao().find("old"))
                assertEquals("https://example.org/old",upgraded.materialLinks().find("old"))
                val rule=upgraded.materialLinks().rules().single()
                assertEquals("https://example.org/49824",rule.renderLink("49824"))
                assertTrue(rule.excludedIds().isEmpty())
                upgraded.materialLinks().saveRule(rule.withExclusions(setOf("old"))){true}
                assertEquals(setOf("old"),upgraded.materialLinks().rules().single().excludedIds())
            }finally{upgraded.close()}
        }finally{context.deleteDatabase(name)}
    }

    @Test fun migrationPreservesExistingMediaAndBatch()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="material-links-migration.db"
        context.deleteDatabase(name)
        try{
            val row=MediaEntity("old","PDF","old.bin","Old","old.pdf","application/pdf",10,1)
            val batch=ImportBatchEntity("oldbatch","COPY",1)
            val old=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            try{
                old.mediaDao().insert(row);old.importDao().insertBatch(batch)
                old.openHelper.writableDatabase.execSQL("DROP TABLE material_link_undo")
                old.openHelper.writableDatabase.execSQL("DROP TABLE material_link_rules")
                old.openHelper.writableDatabase.execSQL("DROP TABLE material_source_links")
                old.openHelper.writableDatabase.execSQL("DROP TABLE import_batch_links")
                old.openHelper.writableDatabase.version=14
            }finally{old.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_14_15,MIGRATION_15_16).build()
            try{
                assertEquals(row,upgraded.mediaDao().find("old"))
                assertEquals(batch,upgraded.importDao().batch("oldbatch"))
                assertNull(upgraded.materialLinks().find("old"))
                upgraded.materialLinks().save("old","https://example.org"){true}
                assertEquals("https://example.org",upgraded.materialLinks().find("old"))
            }finally{upgraded.close()}
        }finally{context.deleteDatabase(name)}
    }
}
