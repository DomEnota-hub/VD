package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
class ViewerOverlayLayoutTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(sdk=[35],qualifiers="ru-w731dp-h411dp-land")
    fun landscapeVideoKeepsActionsInHeaderAndTimelineBelow() {
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("test_viewport")) {
                GalleryVideoChrome(true,false,false,false,2000,60000,false,true,{},{},{},{},{})
                ViewerActionOverlay(true,true,true,"5 декабря 2026","16:31",false,{},{},{},{},{},{},{})
            }
        }
        compose.onNodeWithTag("viewer_action_bar").assertDoesNotExist()
        val header=compose.onNodeWithTag("viewer_header").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val timeline=compose.onNodeWithTag("viewer_timeline").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(header.bottom<timeline.top)
        compose.onNodeWithContentDescription("Теги").assertHasClickAction().assertIsDisplayed()
        compose.onNodeWithContentDescription("Ещё").assertHasClickAction().assertIsDisplayed()
    }

    @Test fun hiddenChromeShowsOnlyTemporarySeekTimelineAndClearsItOnFinishOrLock() {
        var seeking by mutableStateOf(false)
        var locked by mutableStateOf(false)
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                GalleryVideoChrome(false,locked,false,true,2000,60000,false,true,
                    {},{},{},{},{},opacity=0f,showSeekTimeline=seeking)
                ViewerActionOverlay(false,true,false,"5 декабря 2026","16:31",false,
                    {},{},{},{},{},{},{})
            }
        }
        compose.onNodeWithTag("viewer_timeline").assertDoesNotExist()
        compose.runOnIdle { seeking=true }
        compose.onNodeWithTag("viewer_timeline").assertIsDisplayed()
        compose.onNodeWithTag("viewer_header").assertDoesNotExist()
        compose.onNodeWithTag("viewer_action_bar").assertDoesNotExist()
        compose.onNodeWithContentDescription("Пауза").assertDoesNotExist()
        compose.onNodeWithContentDescription("Заблокировать управление").assertDoesNotExist()
        compose.runOnIdle { seeking=false }
        compose.onNodeWithTag("viewer_timeline").assertDoesNotExist()
        compose.runOnIdle { seeking=true;locked=true }
        compose.onNodeWithTag("viewer_timeline").assertDoesNotExist()
    }

    @Test fun portraitVideoActionsTimelineAndViewportDoNotOverlapOrResize() {
        var visible by mutableStateOf(true)
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("test_viewport")) {
                GalleryVideoChrome(visible,false,false,false,2000,60000,false,true,
                    {},{},{},{},{})
                ViewerActionOverlay(visible,true,false,"5 декабря 2026","16:31",false,
                    {},{},{},{},{},{},{})
            }
        }
        fun bounds(tag:String)=compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root=bounds("test_viewport")
        val header=bounds("viewer_header")
        val actions=bounds("viewer_action_bar")
        val timeline=bounds("viewer_timeline")
        assertTrue(header.bottom<timeline.top)
        assertTrue(timeline.bottom<=actions.top+1f)
        assertTrue(actions.bottom<=root.bottom+1f)
        compose.onNodeWithContentDescription("Ещё").assertHasClickAction()
        compose.runOnIdle{visible=false}
        compose.onNodeWithTag("viewer_header").assertDoesNotExist()
        compose.onNodeWithTag("viewer_action_bar").assertDoesNotExist()
        compose.onNodeWithTag("viewer_timeline").assertDoesNotExist()
        assertEquals(root,bounds("test_viewport"))
    }
}
