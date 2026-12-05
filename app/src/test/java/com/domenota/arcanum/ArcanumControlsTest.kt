package com.domenota.arcanum

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.domenota.arcanum.designsystem.ArcanumTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="ru-w411dp-h731dp")
class ArcanumControlsTest {
    @get:Rule val compose=createComposeRule()

    @Test fun menuSelectionAndSwitchStayInteractive() {
        var selected by mutableIntStateOf(2)
        var enabled by mutableStateOf(false)
        compose.setContent {
            ArcanumTheme {
                Column {
                    ArcanumMenuRow("2 в ряд",selected==2,{selected=2},{GridModeGlyph(2)})
                    ArcanumMenuRow("3 в ряд",selected==3,{selected=3},{GridModeGlyph(3)})
                    ArcanumSwitch(enabled,{enabled=it},Modifier.testTag("labels_switch"))
                    ArcanumSwitch(false,{},Modifier.testTag("disabled_switch"),enabled=false)
                }
            }
        }
        compose.onNodeWithText("2 в ряд").assertIsSelected()
        compose.onNodeWithText("3 в ряд").performClick().assertIsSelected()
        compose.onNodeWithText("2 в ряд").assertIsNotSelected()
        compose.onNodeWithTag("labels_switch").assertIsOff().performClick().assertIsOn()
        compose.onNodeWithTag("disabled_switch").assertIsNotEnabled().assertIsOff()
    }

    @Test fun aboutShowsFourDestinationsAndActualBuildIdentity() {
        compose.setContent {ArcanumTheme {AboutScreen({true},null,null)}}
        compose.onNodeWithText("Arcanum").assertIsDisplayed()
        compose.onNodeWithText(BuildConfig.VERSION_NAME).assertExists()
        compose.onNodeWithText("Диагностика").assertExists()
        compose.onNodeWithText("Компоненты и библиотеки").assertExists()
        compose.onNodeWithText("Лицензии открытого ПО").assertExists()
        compose.onNodeWithText("Сведения о сборке").performClick()
        compose.onNodeWithText("Код версии").assertExists()
        compose.onNodeWithText(BuildConfig.VERSION_CODE.toString()).assertExists()
        compose.onNodeWithText("SHA").assertExists()
        compose.onNodeWithText("Копировать сведения").assertHasClickAction()
    }
}
