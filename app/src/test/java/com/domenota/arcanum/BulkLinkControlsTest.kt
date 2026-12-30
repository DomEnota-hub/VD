package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class BulkLinkControlsTest{
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()
    @Test fun conditionsAndBoundsCanBeEditedAndCleared(){
        var state by mutableStateOf("NO")
        var lower by mutableStateOf<Int?>(4)
        var upper by mutableStateOf<Int?>(5)
        compose.setContent{MaterialTheme{Column{
            LinkPresence("Спецсимволы",state,true,anyLabel="Разрешить"){state=it}
            LinkBounds(lower,upper,true){a,b->lower=a;upper=b}
        }}}
        compose.onNodeWithText("Разрешить").performClick()
        compose.onNodeWithTag("link_rule_min").performTextReplacement("6")
        compose.onNodeWithTag("link_rule_max").performTextClearance()
        compose.runOnIdle{assertEquals("ANY",state);assertEquals(6,lower);assertNull(upper)}
        compose.onNodeWithText("Нет").performClick()
        compose.runOnIdle{assertEquals("NO",state)}
    }
    @Test fun plainAddressAndSeparatorPreview(){
        var address by mutableStateOf("site.ru/video/")
        var separator by mutableStateOf("/")
        compose.setContent{MaterialTheme{LinkAddressEditor(address,separator,true,{address=it},{separator=it},"49824")}}
        compose.onNodeWithTag("link_rendered").assertTextEquals("www.site.ru/video/49824")
        compose.onNodeWithTag("link_address").performTextReplacement("lalala.boom/shutka")
        compose.onNodeWithTag("link_rendered").assertTextEquals("www.lalala.boom/shutka/49824")
        compose.onNodeWithTag("link_address").performTextReplacement("хрен")
        compose.onNodeWithTag("link_rendered").assertTextEquals("хрен/49824")
        compose.onNodeWithTag("link_separator_none").performClick()
        compose.onNodeWithTag("link_rendered").assertTextEquals("хрен49824")
    }
    @Test
    @Config(qualifiers = "ru-w720dp-h360dp-land")
    fun assignedUrlCanBePreviewedReplacedAndUndoneFromWizard() {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            compose.activity, com.domenota.arcanum.database.CatalogDatabase::class.java,
        ).build()
        val before = "https://old.example/media/123?token=%2F#page-2"
        val after = "https://new.example/media/123?token=%2F#page-2"
        fun saved() = kotlinx.coroutines.runBlocking { db.materialLinks().find("file") }
        try {
            kotlinx.coroutines.runBlocking {
                db.mediaDao().insert(com.domenota.arcanum.database.MediaEntity(
                    "file", "VIDEO", "file.bin", "123", "123.mp4", "video/mp4", 10, 1,
                ))
                db.materialLinks().save("file", before) { true }
            }
            compose.setContent { MaterialTheme { BulkMaterialLinksScreen(db, { true }, onClose = {}) } }
            compose.onNodeWithContentDescription("Заменить часть назначенных ссылок")
                .assertIsDisplayed().performClick()
            compose.onNodeWithText("Текущий домен").performScrollTo().performTextInput("old.example")
            compose.onNodeWithText("Новый домен").performScrollTo().performTextInput("new.example")
            compose.onNodeWithText("Предпросмотр").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Заменить · 1").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(before, saved())
            compose.onNodeWithText("Заменить · 1").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Отменить замену").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(after, saved())
            compose.onNodeWithText("Отменить замену").assertIsDisplayed().performClick()
            compose.waitUntil(10_000) { saved() == before }
        } finally {
            db.close()
        }
    }

    @Test fun persistedDraftIncludesUnfinishedValuesAndExclusions(){
        val context=androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val store=BulkLinkDraftStore(context);store.clear()
        try{
            val rule=com.domenota.arcanum.database.MaterialLinkRuleEntity("draft",name="",template="незавершённый",
                minDigits=9,maxDigits=2,separator="_").withExclusions(setOf("one","two"))
            val value=BulkLinkDraftSession(rule,"VIDEO","cycle","Series",false)
            store.save(value)
            assertEquals(value,BulkLinkDraftStore(context).load())
            store.clear()
            assertNull(BulkLinkDraftStore(context).load())
        }finally{store.clear()}
    }
    @Test fun unfinishedRuleRestoresAfterAuthorizedScreenIsRemoved(){
        val context=compose.activity.applicationContext
        val store=BulkLinkDraftStore(context)
        store.clear()
        val db=androidx.room.Room.inMemoryDatabaseBuilder(context,com.domenota.arcanum.database.CatalogDatabase::class.java).build()
        var authorized by mutableStateOf(true)
        val rule=com.domenota.arcanum.database.newMaterialLinkRule("restore").copy(name="Черновик",template="lalala.boom/shutka",minDigits=4,maxDigits=5)
        store.save(BulkLinkDraftSession(rule))
        try{
            compose.setContent{MaterialTheme{if(authorized)OrganizationHub(db,{authorized})}}
            compose.onNodeWithTag("link_rule_name").assertExists().performTextReplacement("Мой черновик")
            compose.onNodeWithTag("link_address").performTextReplacement("хрен с пробелами")
            compose.runOnIdle{authorized=false}
            compose.onNodeWithTag("link_address").assertDoesNotExist()
            compose.runOnIdle{authorized=true}
            compose.onNodeWithTag("link_address").assertTextContains("хрен с пробелами")
            compose.onNodeWithTag("link_rule_name").assertTextContains("Мой черновик")
            compose.runOnIdle{
                val restored=requireNotNull(store.load()).rule
                assertEquals(4,restored.minDigits);assertEquals(5,restored.maxDigits)
            }
        }finally{store.clear();db.close()}
    }
    @Test fun completeMatchListSupportsExclusionBeyondFirstSix(){
        val db=androidx.room.Room.inMemoryDatabaseBuilder(compose.activity,com.domenota.arcanum.database.CatalogDatabase::class.java).build()
        val photos=PrivatePhotos(compose.activity){true}
        val rule=com.domenota.arcanum.database.MaterialLinkRuleEntity("rule","Site","site.ru/video")
        val results=List(16){index->
            val id=(10000+index).toString()
            val candidate=com.domenota.arcanum.database.MaterialLinkCandidate(id,id,id+".mp4","VIDEO",null)
            com.domenota.arcanum.database.evaluateMaterialLink(candidate,listOf(rule),true)
        }
        var excluded by mutableStateOf(emptySet<String>())
        try{
            compose.setContent{MaterialTheme{RuleMatchList(results,excluded,rule,db,photos,{true},true,true,false,
                onExcluded={excluded=it},onOpen={},onClose={})}}
            compose.onNodeWithTag("link_matches_list").performScrollToIndex(14)
            compose.onNodeWithTag("link_match_10014").assertIsOn().performClick()
            compose.runOnIdle{assertEquals(setOf("10014"),excluded)}
            compose.onNodeWithTag("link_match_10014").assertIsOff().performClick()
            compose.runOnIdle{assertTrue(excluded.isEmpty())}
        }finally{photos.clearMemory();db.close()}
    }
    @Test fun fileInfoRelationsAreIndividuallyClickable(){
        var chosen:FileRelationTarget?=null
        val first=FileRelationTarget("TAG","tag-a","Одинаковое имя")
        val second=FileRelationTarget("TAG","tag-b","Одинаковое имя")
        compose.setContent{MaterialTheme{FileRelationRows(listOf(first,second),true){chosen=it}}}
        compose.onNodeWithTag("file_relation_TAG_tag-b").performClick()
        compose.runOnIdle{assertEquals(second,chosen)}
        compose.onNodeWithTag("file_relation_TAG_tag-a").performClick()
        compose.runOnIdle{assertEquals(first,chosen)}
    }
    @Test fun viewerSessionSurvivesCatalogRecompositionAndRejectsRemovedRows(){
        val store=LibrarySessionStore()
        val sort=com.domenota.arcanum.database.LibrarySort.NEWEST
        val section=com.domenota.arcanum.database.LibraryScope.ALL
        val item=com.domenota.arcanum.database.MediaEntity("video","VIDEO","video.bin","49824","49824.mp4","video/mp4",10,1)
            .copy(sha256="a".repeat(64),positionMs=28000,durationMs=90000)
        val session=store.obtain("library",sort,null)
        session.viewing.value=item
        val restored=store.obtain("library",sort,null)
        assertSame(session,restored)
        assertEquals(item,restored.viewing.value)
        assertEquals(28000L,restoreSessionViewer(item,item.copy(positionMs=24000),section)?.positionMs)
        assertNull(restoreSessionViewer(item,null,section))
        assertNull(restoreSessionViewer(item,item.copy(trashedAt=3),section))
        assertEquals(1000L,restoreSessionViewer(item,item.copy(sha256="b".repeat(64),positionMs=1000),section)?.positionMs)
        restored.viewing.value=null
        assertNull(store.obtain("library",sort,null).viewing.value)
        assertNull(store.obtain("another-context",sort,null).viewing.value)
    }
    @Test fun importSourceAppearsBeforeAssignmentsAndCyclesLiveUnderCollection(){
        val context=compose.activity.applicationContext
        val db=androidx.room.Room.inMemoryDatabaseBuilder(context,com.domenota.arcanum.database.CatalogDatabase::class.java).build()
        val draft=ImportDraft().apply{mode=com.domenota.arcanum.database.ImportMode.COPY}
        val sources=listOf(ImportSource("content://test/one","49876.mp4","video/mp4",10L,SourceKind.VIDEO))
        try{
            compose.setContent{MaterialTheme{ImportConfirmationDialog(
                summarizeSources(sources),false,{}, {},catalog=db,sources=sources,
                onAssignedBatchConfirm={_,_,_,_->},draft=draft)}}
            compose.onNodeWithTag("import_source_link").assertExists().performScrollTo().performTextReplacement("lalala.boom/shutka")
            compose.onNodeWithText("Назначить цикл").assertDoesNotExist()
            compose.onNodeWithTag("import_assign_COLLECTION").performScrollTo().performClick()
            compose.onNodeWithText("Обычная коллекция").assertIsDisplayed()
            compose.onNodeWithText("Цикл").assertIsDisplayed().performClick()
            compose.onNodeWithText("Выбрать цикл").assertIsDisplayed()
            compose.runOnIdle{assertEquals("lalala.boom/shutka",draft.assignments.sourceLink)}
        }finally{db.close()}
    }
    @Test fun transferStatusesRemainSeparateAndManualCountIsConditional(){
        var summary by mutableStateOf(MovePreflight(9,2,1,3))
        compose.setContent{MaterialTheme{MovePreflightSummary(summary)}}
        compose.onNodeWithText("К переносу").assertIsDisplayed()
        compose.onNodeWithText("Нужен доступ").assertIsDisplayed()
        compose.onNodeWithText("Не поддерж.").assertIsDisplayed()
        compose.onNodeWithText("С подтверждением").assertIsDisplayed()
        compose.runOnIdle{summary=summary.copy(manual=0)}
        compose.onNodeWithText("С подтверждением").assertDoesNotExist()
    }
}
