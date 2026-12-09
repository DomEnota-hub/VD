package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class CatalogRuleControlsTest {
    @get:Rule val compose=createAndroidComposeRule<ComponentActivity>()

    @Test fun iconStatesAreExclusiveReachableAndDisabledWhenBusy() {
        var selected by mutableStateOf("ANY")
        var enabled by mutableStateOf(true)
        val all="Любое состояние: Избранное"
        val yes="В избранном"
        val no="Не в избранном"
        compose.setContent { MaterialTheme {
            Column(Modifier.width(304.dp)) {
                RuleStatePicker("Избранное",selected,yes,no,Icons.Outlined.Favorite,
                    Icons.Outlined.FavoriteBorder,enabled){selected=it}
            }
        }}
        for(label in listOf(all,yes,no)) compose.onNodeWithContentDescription(label)
            .assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription(all).assertIsOn()
        compose.onNodeWithContentDescription(yes).performClick().assertIsOn()
        compose.onNodeWithContentDescription(all).assertIsOff()
        compose.onNodeWithContentDescription(no).performClick().assertIsOn()
        compose.onNodeWithContentDescription(yes).assertIsOff()
        compose.onNodeWithContentDescription(all).performClick().assertIsOn()
        compose.runOnIdle{assertEquals("ANY",selected);enabled=false}
        for(label in listOf(all,yes,no)) compose.onNodeWithContentDescription(label).assertIsNotEnabled()
    }

    @Test fun zeroAndPendingCountsHaveDistinctAccessibleMeaning() {
        var count by mutableStateOf<Int?>(0)
        compose.setContent { MaterialTheme { CatalogCountBadge(count) } }
        compose.onNodeWithContentDescription("0 материалов").assertExists()
        compose.runOnIdle{count=null}
        compose.onNodeWithContentDescription("Подсчёт материалов").assertExists()
        compose.onNodeWithContentDescription("0 материалов").assertDoesNotExist()
        compose.runOnIdle{count=12}
        compose.onNodeWithContentDescription("12 материалов").assertExists()
    }
}
