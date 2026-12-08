package com.domenota.arcanum.database

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,35])
class PersonExtrasTest {
    private lateinit var db:CatalogDatabase
    @Before fun setup(){
        db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java)
            .addCallback(object:RoomDatabase.Callback(){override fun onCreate(db:SupportSQLiteDatabase){
                installCatalogSearch(db);installPersonAutoTags(db)
            }}).build()
    }
    @After fun close(){db.close()}
    private suspend fun seed(){
        for(id in listOf("p","q"))db.relationsDao().savePerson(PersonEntity(id,id,id),emptyList(),emptyList()){true}
        for(id in listOf("t","u"))db.organizationDao().insertTag(TagEntity(id,id,id))
        for(id in listOf("a","b","c"))db.mediaDao().insert(MediaEntity(id,"VIDEO",id+".bin",id,id+".mp4","video/mp4",9L,1L))
    }
    @Test fun selectedPersonLabelsReflectActualTemplates()=runBlocking<Unit>{
        seed();val dao=db.personExtrasDao()
        dao.saveAutoTags("p",emptySet(),setOf("t"),false){true}
        dao.saveAutoTags("q",emptySet(),setOf("t","u"),false){true}
        val both=dao.templateLabels(listOf("p","q")).first()
        assertEquals(3,both.size)
        assertEquals(setOf("t","u"),both.map{it.tagId}.toSet())
        assertEquals(listOf(PersonTemplateLabel("p","p","t","t")),dao.templateLabels(listOf("p")).first())
        dao.saveAutoTags("p",setOf("t"),emptySet(),false){true}
        assertTrue(dao.templateLabels(listOf("p")).first().isEmpty())
    }
    @Test fun templatesAreOneTimeAssignmentsAndNeverRemoveMediaTags()=runBlocking<Unit>{
        seed();val x=db.personExtrasDao();val r=db.relationsDao();val o=db.organizationDao()
        x.saveAutoTags("p",emptySet(),setOf("t"),false){true}
        x.saveAutoTags("q",emptySet(),setOf("t"),false){true}
        r.applyLinks(listOf("a"),emptySet(),emptySet(),setOf("p","q"),emptySet()){true}
        assertEquals(listOf("t"),o.tagIds("a"))
        x.saveAutoTags("p",setOf("t"),emptySet(),false){true}
        r.removePersonLink("a","q")
        assertEquals(listOf("t"),o.tagIds("a"))
        o.removeTag("a","t")
        r.applyLinks(listOf("b"),emptySet(),emptySet(),setOf("q"),emptySet()){true}
        assertEquals(listOf("t"),o.tagIds("b"))
        o.removeTag("b","t")
        r.applyLinks(listOf("b"),emptySet(),emptySet(),setOf("q"),emptySet()){true}
        assertTrue(o.tagIds("b").isEmpty())
        assertTrue(o.tagIds("a").isEmpty())
        assertTrue(o.tagIds("c").isEmpty())
    }
    @Test fun explicitBackfillOnlyNewTagsAndRollback()=runBlocking<Unit>{
        seed();val x=db.personExtrasDao();val r=db.relationsDao();val o=db.organizationDao()
        r.applyLinks(listOf("a","b"),emptySet(),emptySet(),setOf("p"),emptySet()){true}
        x.saveAutoTags("p",emptySet(),setOf("t"),false){true}
        assertTrue(o.tagIds("a").isEmpty())
        db.mediaDao().setTrashed("b",10L)
        x.saveAutoTags("p",setOf("t"),setOf("t","u"),true){true}
        assertEquals(listOf("u"),o.tagIds("a"));assertTrue(o.tagIds("b").isEmpty())
        assertTrue(runCatching{x.saveAutoTags("p",setOf("t","u"),setOf("missing"),true){true}}.isFailure)
        assertEquals(setOf("t","u"),x.autoTagIds("p").toSet())
        assertTrue(runCatching{x.saveAutoTags("p",setOf("t","u"),emptySet(),false){false}}.isFailure)
        r.deleteDirectory("PERSON","p"){true}
        assertEquals(listOf("u"),o.tagIds("a"))
    }
    @Test fun sourcesAndTemplatesFollowMergesWithoutDeletingMedia()=runBlocking<Unit>{
        seed();val x=db.personExtrasDao();val r=db.relationsDao();val o=db.organizationDao()
        x.saveSource("p",null,"Профиль","https://example.org/person"){true}
        assertTrue(runCatching{x.saveSource("p",null,"Дубликат","https://example.org/person"){true}}.isFailure)
        x.saveSource("p","https://example.org/person","Новый профиль","https://example.org/actor"){true}
        x.saveAutoTags("p",emptySet(),setOf("t"),false){true}
        assertFalse(r.tagDirectory("",unused=true).first().any{it.id=="t"})
        r.mergeTags("t","u"){true}
        r.mergePeople("p","q"){true}
        assertEquals(listOf("u"),x.autoTagIds("q"))
        assertEquals("Новый профиль",x.sources("q").first().single().title)
        r.addPerson(MediaPersonEntity("a","q"))
        assertEquals(listOf("u"),o.tagIds("a"))
        assertTrue(runCatching{x.removeSource("q","https://example.org/actor"){false}}.isFailure)
        x.removeSource("q","https://example.org/actor"){true}
        assertTrue(x.sources("q").first().isEmpty())
        r.deleteDirectory("PERSON","q"){true}
        assertEquals(listOf("u"),o.tagIds("a"))
    }
    @Test fun urlValidationRejectsNonWebAndCredentials(){
        for(url in listOf("file:///data/private","content://media/1","intent://test","javascript:alert(1)","https://","https://user:pass@example.org","https://example.org/space here","https://example.org:70000"))assertNull(url,validPersonSourceUrl(url))
        assertEquals("https://example.org/actor?q=1",validPersonSourceUrl(" https://example.org/actor?q=1 "))
        assertNotNull(validPersonSourceUrl("http://example.org"))
    }
}
