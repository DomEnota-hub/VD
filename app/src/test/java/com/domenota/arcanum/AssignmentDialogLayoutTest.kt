package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.domenota.arcanum.database.DirectoryRow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class AssignmentDialogLayoutTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun resultCountAndCreateRowDoNotMoveTitleSearchOrFooter()=assertStableResults(false)
    @Test fun compactSearchDoesNotJumpDuringDebounceOrCreate()=assertStableResults(true)

    private fun assertStableResults(compact:Boolean) {
        var term by mutableStateOf("")
        var matches by mutableStateOf(emptyList<DirectoryRow>())
        var loading by mutableStateOf(false)
        compose.setContent {
            AssignmentDialog({},compact=compact,title={Text("Теги")},text={
                AssignmentSearchField(term,{term=it},"TAG",true)
                AssignmentResults("TAG",matches,true,{},if(!loading && term.isNotBlank() && matches.isEmpty())"Создать «"+term+"»" else null,{},compact=compact,loading=loading)
            },confirmButton={TextButton(onClick={}){Text("Сохранить")}})
        }
        compose.onNodeWithTag("assignment_search").performClick()
        compose.onNodeWithTag("assignment_search").performTextInput("Лес")
        compose.waitForIdle()
        val tags=listOf("assignment_dialog","assignment_title","assignment_search","assignment_footer","assignment_results")
        fun bounds()=tags.map{compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot}
        val before=bounds()
        compose.runOnIdle{loading=true;matches=emptyList()}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.runOnIdle{loading=false}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.runOnIdle{matches=List(40){DirectoryRow("id"+it,"Лес "+it,0)}}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.onNodeWithTag("assignment_search").assertIsFocused().performTextInput("а")
        compose.runOnIdle{matches=emptyList()}
        compose.waitForIdle()
        assertEquals(before,bounds())
        compose.onNodeWithText("Создать «Леса»").assertHasClickAction()
    }
}
