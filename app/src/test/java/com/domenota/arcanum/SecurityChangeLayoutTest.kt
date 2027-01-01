package com.domenota.arcanum

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.AccessState
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w840dp-h378dp-land-mdpi")
class SecurityChangeLayoutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun changeAccessKeepsActionsAboveTheImeAndCancelsWithoutApplying() {
        val context = compose.activity.application
        val manager = AccessManager(context, biometricAvailable = { true })
        val setup = SetupStore(context)
        runBlocking {
            manager.configure(ProtectionMode.NONE, manager.initialConfigurationPermit())
            setup.finishPermissions(manager.state.value)
        }
        val vm = SecurityViewModel(context, manager, setup, SecurityOptionsStore(context), android.os.SystemClock::elapsedRealtime)
        try {
            compose.runOnIdle { vm.enterForeground(true) }
            compose.setContent {
                ArcanumTheme {
                    if (vm.changeStage == ChangeStage.SELECT_NEW) NewAccessModeScreen(vm, {}, {})
                    else SecuritySettingsScreen(vm, {}, {}, {})
                }
            }
            compose.onNodeWithText("Изменить способ доступа").performScrollTo().performClick()
            compose.onNodeWithTag("new_access_screen").assertIsDisplayed()
            compose.onNodeWithText("Новый способ доступа").assertIsDisplayed()
            compose.onNodeWithText("Изменить способ доступа").assertDoesNotExist()
            compose.onNodeWithTag(SecurityTags.mode(ProtectionMode.PIN)).performScrollTo().performClick()
            val save = compose.onNodeWithTag(SecurityTags.SAVE)
            save.assertIsDisplayed().assertIsNotEnabled()
            val firstPin = compose.onNodeWithTag(SecurityTags.PIN)
            firstPin.performScrollTo().performTextInput("246810")
            val secondPin = compose.onNodeWithTag(SecurityTags.CONFIRM_PIN)
            secondPin.performScrollTo().performTextInput("246810")

            val keyboardHeight = 122
            var windowHeight = 0
            compose.runOnIdle {
                assertNull(ShadowDialog.getLatestDialog())
                val content = compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
                windowHeight = content.rootView.height
                val ime = WindowInsetsCompat.Type.ime()
                ViewCompat.dispatchApplyWindowInsets(content, WindowInsetsCompat.Builder()
                    .setVisible(ime, true).setInsets(ime, Insets.of(0, 0, 0, keyboardHeight)).build())
            }
            save.assertIsEnabled().assertIsDisplayed()
            val cancel = compose.onNodeWithText("Отмена")
            cancel.assertIsDisplayed()
            assertTrue(save.fetchSemanticsNode().boundsInRoot.bottom <= windowHeight - keyboardHeight)
            assertTrue(cancel.fetchSemanticsNode().boundsInRoot.bottom <= windowHeight - keyboardHeight)
            cancel.performTouchInput { click(center) }
            compose.onNodeWithText("Новый способ доступа").assertDoesNotExist()
            assertEquals(ProtectionMode.NONE, manager.state.value.mode)
        } finally {
            compose.runOnIdle { vm.invalidateSession() }
        }
    }

    @Test
    @Config(qualifiers = "ru-w411dp-h731dp-port-mdpi")
    fun fingerprintRemainsNearMidScreenAndRequestsAuthentication() {
        var requested = false
        compose.setContent {
            ArcanumTheme {
                AuthenticationScreen(AccessState(ProtectionMode.BIOMETRIC, false), true, false, 0,
                    null, false, "Arcanum заблокирован", SecurityTags.PIN, {}, { requested = true }, {})
            }
        }
        val fingerprint = compose.onNodeWithContentDescription(
            compose.activity.getString(R.string.security_use_biometric)
        )
        fingerprint.assertIsDisplayed()
        val y = fingerprint.fetchSemanticsNode().boundsInRoot.center.y
        val viewport = compose.onNodeWithTag("authentication_surface").fetchSemanticsNode().boundsInRoot
        assertTrue(y > viewport.top + viewport.height * .49f)
        assertTrue(y < viewport.top + viewport.height * .64f)
        fingerprint.performTouchInput { click(center) }
        compose.runOnIdle { assertTrue(requested) }
    }
}
