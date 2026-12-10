package com.domenota.arcanum.database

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
class MaterialLinkRulesTest{
    private val primary=MaterialLinkRuleEntity("a","Main","https://example.org/group/video/file/{id}")
    private val backup=MaterialLinkRuleEntity("b","Backup","https://backup.example/file/{id}",digits="YES",minDigits=6,maxDigits=null,letters="ANY",symbols="ANY")
    private val prefix=backup.copy(id="c",minDigits=null,prefix="df")
    private val underscore=backup.copy(id="d",minDigits=null,symbols="YES",allowedSymbols="_",containsText="_")
    private fun candidate(name:String)=MaterialLinkCandidate(name,name,name+".mp4","VIDEO",null)
    @Test fun digitBoundsLeadingZerosSpecialsAndConflict(){
        val rules=listOf(primary,backup,prefix,underscore)
        fun result(name:String)=evaluateMaterialLink(candidate(name),rules,true)
        assertEquals("https://example.org/group/video/file/00082",result("00082").url)
        assertEquals(MaterialLinkState.MATCHED,result("1234").state)
        assertEquals(MaterialLinkState.NO_MATCH,result("123").state)
        assertEquals("https://backup.example/file/498246",result("498246").url)
        assertEquals("https://backup.example/file/df3217",result("df3217").url)
        assertEquals("https://backup.example/file/321_987",result("321_987").url)
        assertEquals(MaterialLinkState.NO_MATCH,result("321!987").state)
        assertEquals(MaterialLinkState.NO_MATCH,result("Episode 12").state)
        val conflict=evaluateMaterialLink(candidate("49824"),listOf(primary,primary.copy(id="z",template="https://other.example/{id}")),true)
        assertEquals(MaterialLinkState.CONFLICT,conflict.state)
        assertEquals(MaterialLinkState.EXISTING,evaluateMaterialLink(candidate("49824").copy(url="https://old.example"),rules,true).state)
        assertEquals(MaterialLinkState.NO_MATCH,evaluateMaterialLink(candidate("49824").copy(title="episode"),rules,false).state)
    }
    @Test fun anyModeDoesNotTurnForbiddenSpecialsIntoCatchAll(){
        val rule=primary.copy(matchMode="ANY",letters="ANY",prefix="df")
        assertTrue(rule.matches("12345"))
        assertTrue(rule.matches("df123"))
        assertFalse(rule.matches("abc"))
        assertFalse(rule.matches("123456"))
        assertFalse(rule.matches("df_123"))
        val specialsOnly=primary.copy(digits="ANY",minDigits=null,maxDigits=null,letters="ANY",symbols="YES",allowedSymbols="_")
        specialsOnly.validate()
        assertTrue(specialsOnly.matches("12_34"));assertFalse(specialsOnly.matches("1234"))
    }
    @Test fun simpleAddressesAndRuleSpecificExclusions(){
        assertEquals("www.site.ru/video/00082",renderMaterialLink("site.ru/video","00082"))
        assertEquals("www.site.ru/video/00082",renderMaterialLink("site.ru/video/","00082"))
        assertEquals("хрен/00082",renderMaterialLink("хрен","00082"))
        assertEquals("www.site.ru/v=00082",renderMaterialLink("site.ru/v=","00082",""))
        assertEquals("www.site.ru/video_00082",renderMaterialLink("site.ru/video","00082","_"))
        assertEquals("http://site.ru/00082",renderMaterialLink("http://site.ru/","00082"))
        assertEquals("https://site.ru/video/00082",materialSourceOpenUrl("site.ru/video/00082"))
        assertNotNull(materialSourceOpenUrl("хрен/00082"))
        assertNull(materialSourceOpenUrl("not a real address"))
        assertEquals("intent://bad",validMaterialSourceUrl("intent://bad"))
        assertEquals("file:///bad",validMaterialSourceUrl("file:///bad"))
        assertNull(materialSourceOpenUrl("intent://bad"))
        assertNull(materialSourceOpenUrl("file:///bad"))
        val row=candidate("49824")
        val simple=primary.copy(template="site.ru/video").withExclusions(setOf(row.id))
        simple.validate()
        assertEquals(MaterialLinkState.NO_MATCH,evaluateMaterialLink(row,listOf(simple),true).state)
        assertEquals("https://example.org/group/video/file/49824",evaluateMaterialLink(row,listOf(simple,primary),true).url)
        val old=primary.forSimpleEditor()
        assertEquals(primary.renderLink("49824"),old.renderLink("49824"))
    }
    @Test fun arbitraryAddressNeedsNoFilterOrToken(){
        val row=candidate("49876")
        val rule=newMaterialLinkRule("plain").copy(template="lalala.boom/shutka")
        rule.validate()
        assertTrue(rule.matches("49876"))
        assertTrue(rule.matches("df_3217"))
        assertEquals("www.lalala.boom/shutka/49876",evaluateMaterialLink(row,listOf(rule),true).url)
        assertEquals("www.lalala.boom/shutka/49876",rule.copy(template="lalala.boom/shutka/").renderLink("49876"))
        assertEquals("www.lalala.boom/shutka/49876",rule.copy(template="www.lalala.boom/shutka").renderLink("49876"))
        assertEquals("https://lalala.boom/shutka/49876",rule.copy(template="https://lalala.boom/shutka").renderLink("49876"))
        assertEquals("хрен с пробелами/49876",rule.copy(template="хрен с пробелами").renderLink("49876"))
        assertNull(materialSourceOpenUrl("хрен с пробелами/49876"))
        val inactive=rule.copy(digits="NO",minDigits=9,maxDigits=2)
        inactive.validate()
        assertTrue(inactive.matches("abc"))
        assertFalse(inactive.matches("123"))
        assertEquals(9,inactive.copy(digits="YES").minDigits)
        assertEquals(2,inactive.copy(digits="YES").maxDigits)
    }
    @Test fun urlTemplateOnlyEncodesPathOrQuery(){
        assertEquals("https://example.org/file/a%2Fb%3F%23",renderMaterialLink("https://example.org/file/{id}","a/b?#"))
        assertNull(renderMaterialLink("https://{id}.example.org/file","host"))
        assertNull(renderMaterialLink("https://example.org/#{id}","x"))
        assertNull(renderMaterialLink("file:///{id}","x"))
        assertNull(renderMaterialLink("https://example.org/{id}",".."))
        assertNull(renderMaterialLink("https://example.org/{id}/{id}","x"))
    }
    @Test fun exclusionIsStoredAndPreventsStaleBulkApply()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()
        try{
            val dao=db.materialLinks()
            val rule=primary.copy(template="site.ru/video")
            dao.saveRule(rule){true}
            for(id in listOf("1234","49824")){
                db.mediaDao().insert(MediaEntity(id,"VIDEO",id+".bin",id,id+".mp4","video/mp4",10,1))
            }
            val oldRules=dao.rules()
            val rows=dao.candidates("VIDEO",null){true}
            val old=rows.map{MaterialLinkProposal(it,requireNotNull(evaluateMaterialLink(it,oldRules,true).url))}
            dao.saveRule(rule.withExclusions(setOf("49824"))){true}
            assertTrue(runCatching{dao.applyPreview(old,oldRules,true,null){true}}.isFailure)
            val rules=dao.rules()
            assertEquals(setOf("49824"),rules.single().excludedIds())
            val proposals=rows.map{evaluateMaterialLink(it,rules,true)}.filter{it.state==MaterialLinkState.MATCHED}
                .map{MaterialLinkProposal(it.candidate,requireNotNull(it.url))}
            assertEquals(1,dao.applyPreview(proposals,rules,true,null){true})
            assertEquals("www.site.ru/video/1234",dao.find("1234"))
            assertNull(dao.find("49824"))
            assertEquals(1,dao.undoLast{true})
            assertEquals(setOf("49824"),dao.rules().single().excludedIds())
        }finally{db.close()}
    }
    @Test fun applyRechecksAndUndoOnlyUnchangedNewLinks()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),CatalogDatabase::class.java).build()
        try{
            val dao=db.materialLinks()
            dao.saveRule(primary){true}
            for(id in listOf("1234","49824","88888","12345")){
                db.mediaDao().insert(MediaEntity(id,"VIDEO",id+".bin",id,id+".mp4","video/mp4",10,1))
            }
            dao.save("88888","https://old.example"){true}
            db.mediaDao().setTrashed("12345",3)
            val rules=dao.rules()
            val rows=dao.candidates("VIDEO",null){true}
            val proposals=rows.map{evaluateMaterialLink(it,rules,true)}.filter{it.state==MaterialLinkState.MATCHED}.map{MaterialLinkProposal(it.candidate,requireNotNull(it.url))}
            assertEquals(2,proposals.size)
            assertTrue(runCatching{dao.applyPreview(proposals,rules,true,null){false}}.isFailure)
            assertEquals(2,dao.applyPreview(proposals,rules,true,null){true})
            assertEquals(2,dao.undoCount().first())
            assertTrue(runCatching{dao.applyPreview(proposals,rules,true,null){true}}.isFailure)
            dao.save("1234","https://new.example"){true}
            assertEquals(1,dao.undoLast{true})
            assertEquals("https://new.example",dao.find("1234"))
            assertNull(dao.find("49824"));assertNull(dao.find("12345"))
            assertEquals("https://old.example",dao.find("88888"))
            assertEquals(0,dao.undoCount().first())
            val current=dao.candidates("VIDEO",null){true}.single{it.id=="49824"}
            dao.saveException(current,null,"https://manual.example"){true}
            assertTrue(runCatching{dao.saveException(current,null,"https://wrong.example"){true}}.isFailure)
            assertEquals("https://manual.example",dao.find("49824"))
        }finally{db.close()}
    }
}
