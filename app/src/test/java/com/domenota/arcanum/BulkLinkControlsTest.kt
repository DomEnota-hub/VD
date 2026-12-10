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
        compose.onNodeWithTag("link_rendered").assertTextEquals("site.ru/video/49824")
        compose.onNodeWithTag("link_address").performTextReplacement("хрен")
        compose.onNodeWithTag("link_rendered").assertTextEquals("хрен/49824")
        compose.onNodeWithTag("link_separator_none").performClick()
        compose.onNodeWithTag("link_rendered").assertTextEquals("хрен49824")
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
