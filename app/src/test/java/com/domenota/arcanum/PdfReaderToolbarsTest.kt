package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class PdfReaderToolbarsTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun editorAndPagesAreIndependentAndHiddenCountDisappearsAtZero(){
        var locked by mutableStateOf(false)
        var hidden by mutableIntStateOf(31)
        var enabled by mutableStateOf(true)
        val actions=mutableListOf<String>()
        compose.setContent{MaterialTheme{
            PdfEditingToolbar(locked,false,hidden,enabled,{locked=!locked},
                {actions.add("CROP")},{actions.add("PAGES")},Modifier.width(320.dp))
        }}
        compose.onNodeWithText("Редактировать страницы",substring=true).assertDoesNotExist()
        compose.onNodeWithText("31").assertExists()
        compose.onNodeWithContentDescription("Фиксация X").assertIsNotSelected().performClick()
        compose.onNodeWithContentDescription("Фиксация X").assertIsSelected()
        compose.onNodeWithContentDescription("Редактор").performClick()
        compose.onNodeWithContentDescription("Страницы").performClick()
        compose.runOnIdle{assertEquals(listOf("CROP","PAGES"),actions);hidden=0;enabled=false}
        compose.onNodeWithText("31").assertDoesNotExist()
        compose.onNodeWithContentDescription("Редактор").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Страницы").assertIsNotEnabled()
    }

    @Test fun allSevenActionsRemainReachableInWideAndNarrowPanels(){
        var width by mutableStateOf(395.dp)
        var horizontal by mutableStateOf(false)
        var night by mutableStateOf(false)
        var rotation by mutableIntStateOf(0)
        var selecting by mutableStateOf(false)
        val actions=mutableListOf<String>()
        compose.setContent{MaterialTheme{
            PdfReadingToolbar(horizontal,night,rotation,selecting,true,true,
                {horizontal=!horizontal;actions.add("direction")},
                {night=!night;actions.add("night")},
                {rotation=(rotation+90)%360;actions.add("rotate")},
                {actions.add("outline")},{actions.add("thumbs")},{actions.add("bookmarks")},
                {selecting=!selecting;actions.add("text")},Modifier.width(width))
        }}
        val labels=listOf("Вертикально / горизонтально","Ночной / оригинальный режим","Повернуть",
            "Оглавление","Миниатюры страниц","Закладки","Выделить текст на странице")
        for(w in listOf(395.dp,304.dp)){
            compose.runOnIdle{width=w}
            for(label in labels)compose.onNodeWithContentDescription(label).assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        }
        compose.runOnIdle{
            assertEquals(List(2){listOf("direction","night","rotate","outline","thumbs","bookmarks","text")}.flatten(),actions)
            assertFalse(horizontal);assertFalse(night);assertEquals(180,rotation);assertFalse(selecting)
        }
        compose.onNodeWithContentDescription("Повернуть").assertIsSelected()
    }
}
