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
@Config(sdk=[26,35])
class SmartCollectionsTest {
    @Test fun smartRulesIntersectSearchAndNeverIncludeTrash()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()
        try{
            val m=db.mediaDao()
            val hash="a".repeat(64)
            for(row in listOf(
                MediaEntity("a","PDF","a.bin","Alpha","a.pdf","application/pdf",10,1,favorite=true,sha256=hash),
                MediaEntity("b","IMAGE","b.bin","Beta","b.jpg","image/jpeg",10,1,sha256=hash),
                MediaEntity("c","PDF","c.bin","Gamma","c.pdf","application/pdf",15,1),
                MediaEntity("d","PDF","d.bin","Deleted","d.pdf","application/pdf",10,1,favorite=true,trashedAt=9,sha256=hash)
            ))m.insert(row)
            val all=SmartCollectionRule(MatchMode.ALL,LibraryKind.PDF,RuleState.YES)
            val any=all.copy(mode=MatchMode.ANY)
            suspend fun ids(q:LibraryQuery)=m.libraryRows(q.build()).map{it.id}.toSet()
            assertEquals(setOf("a"),ids(LibraryQuery(smartRule=all)))
            assertEquals(setOf("a","c"),ids(LibraryQuery(smartRule=any)))
            assertEquals(setOf("c"),ids(LibraryQuery(smartRule=any,text="Gamma")))
            assertEquals(setOf("a","b"),ids(LibraryQuery(organizationIssue=OrganizationIssue.DUPLICATES)))
            assertEquals(setOf("b"),ids(LibraryQuery(organizationIssue=OrganizationIssue.WITHOUT_CATEGORY)))
            assertEquals(2,m.observeLibraryCount(LibraryQuery(smartRule=any).build(true)).first())
            val stored=SmartCollectionEntity("rule","PDF",mediaKind="PDF")
            db.smartCollections().save(stored){true}
            assertEquals(LibraryKind.PDF,db.smartCollections().directory("").first().single().rule().kind)
            assertTrue(runCatching{db.smartCollections().delete("rule"){false}}.isFailure)
            db.smartCollections().delete("rule"){true}
            assertEquals(3,m.activeCount())
            assertTrue(db.smartCollections().directory("").first().isEmpty())
        }finally{db.close()}
    }

    @Test fun migrationAddsOnlyRuleTableAndPreservesCatalog()=runBlocking<Unit>{
        val context=ApplicationProvider.getApplicationContext<Context>()
        val name="smart-collections-migration.db"
        context.deleteDatabase(name)
        try{
            val original=Room.databaseBuilder(context,CatalogDatabase::class.java,name).build()
            val media=MediaEntity("pdf","PDF","pdf.bin","Document","doc.pdf","application/pdf",42,1)
            try{
                original.mediaDao().insert(media)
                original.openHelper.writableDatabase.execSQL("DROP TABLE smart_collections")
                original.openHelper.writableDatabase.version=13
            }finally{original.close()}
            val upgraded=Room.databaseBuilder(context,CatalogDatabase::class.java,name).addMigrations(MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16).build()
            try{
                assertEquals(media,upgraded.mediaDao().find(media.id))
                assertTrue(upgraded.smartCollections().directory("").first().isEmpty())
                upgraded.smartCollections().save(SmartCollectionEntity("new","Documents",mediaKind="PDF")){true}
            }finally{upgraded.close()}
        }finally{context.deleteDatabase(name)}
    }
    @Test fun withoutPeopleTracksDirectMarkerAndCollectionLinksButExcludesPdfAndTrash()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()
        try{
            val m=db.mediaDao();val r=db.relationsDao()
            for(id in listOf("direct","inherited","marker","missing","deleted","pdf")){
                val kind=if(id=="pdf")"PDF" else if(id in setOf("marker","inherited"))"VIDEO" else "IMAGE"
                m.insert(MediaEntity(id,kind,"$id.bin",id,id,when(kind){"PDF"->"application/pdf";"VIDEO"->"video/mp4";else->"image/jpeg"},10,1,
                    durationMs=if(kind=="VIDEO")10000L else null,trashedAt=if(id=="deleted")9L else null))
            }
            val q=LibraryQuery(organizationIssue=OrganizationIssue.WITHOUT_PEOPLE)
            suspend fun ids()=m.libraryRows(q.build()).map{it.id}.toSet()
            assertEquals(setOf("direct","inherited","marker","missing"),ids())
            r.savePerson(PersonEntity("p","Person","person"),emptyList(),emptyList()){true}
            r.addPerson(MediaPersonEntity("direct","p"))
            r.saveCollection(CollectionEntity("c","Collection",kind="SERIES")){true}
            r.addCollection(MediaCollectionEntity("inherited","c"))
            r.changeCollectionPeople("c",setOf("p"),emptySet()){true}
            db.annotationDao().saveMarker(VideoMarkerEntity("mark","marker","Mark",0)){true}
            db.annotationDao().addMarkerPerson(MarkerPersonEntity("mark","p"))
            assertEquals(setOf("missing"),ids())
            assertEquals(1,m.observeLibraryCount(q.build(true)).first())
            r.addPerson(MediaPersonEntity("missing","p"))
            assertTrue(ids().isEmpty())
            r.removePersonLink("missing","p")
            assertEquals(setOf("missing"),ids())
        }finally{db.close()}
    }

}
