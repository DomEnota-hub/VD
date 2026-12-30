package com.domenota.arcanum

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.security.AccessState
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStep
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Component routing and request tests. System authentication is deliberately not simulated. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru")
class SecuritySurfaceTest {
    @get:Rule val compose = createComposeRule()

    private val catalog = "CATALOG_TEST_SENTINEL"
    private val access = mutableStateOf(AccessState(ProtectionMode.UNCONFIGURED, false))
    private val step = mutableStateOf(SetupStep.PROTECTION)
    private var selected: ProtectionMode? = null
    private var submittedPin: String? = null
    private var cancelled = false

    private fun render(biometricAvailable: Boolean = false, waiting: Boolean = false) {
        val actions = SecurityActions(
            acceptWelcome = {},
            configure = { mode, _, _ -> selected = mode },
            unlockPin = { pin -> submittedPin = pin },
            requestBiometric = {},
            requestPermissions = {},
            finishPermissions = {},
            cancelUnlockPrompt = { cancelled = true }
        )
        compose.setContent {
            ArcanumTheme {
                SecuritySurface(access.value, step.value, biometricAvailable, waiting,
                    0L, 0L, null, actions, unlockPromptWaiting = waiting) { Text(catalog) }
            }
        }
    }

    @Test fun noProtectionRequiresExplicitSelection() {
        render()
        compose.onNodeWithTag(SecurityTags.SAVE).assertIsNotEnabled()
        compose.onNodeWithTag(SecurityTags.mode(ProtectionMode.NONE)).performScrollTo().performClick()
        compose.onNodeWithTag(SecurityTags.SAVE).performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(ProtectionMode.NONE, selected) }
        // A request alone must not open the catalog.
        compose.onNodeWithText(catalog).assertDoesNotExist()
    }

    @Test fun unavailableBiometricCannotBeSelected() {
        render()
        compose.onNodeWithTag(SecurityTags.mode(ProtectionMode.BIOMETRIC)).assertIsNotEnabled()
        compose.onNodeWithTag(SecurityTags.mode(ProtectionMode.BIOMETRIC_PIN)).assertIsNotEnabled()
    }

    @Test fun pinRequestDoesNotExposeCatalogUntilStateIsUnlocked() {
        access.value = AccessState(ProtectionMode.PIN, false, pinLength = 4)
        step.value = SetupStep.COMPLETE
        render()
        compose.onNodeWithText(catalog).assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("2468")
        compose.runOnIdle { assertEquals("2468", submittedPin) }
        compose.onNodeWithText(catalog).assertDoesNotExist()
        compose.runOnIdle { access.value = access.value.copy(unlocked = true) }
        compose.onNodeWithText(catalog).assertExists()
        compose.runOnIdle { access.value = access.value.copy(unlocked = false) }
        compose.onNodeWithText(catalog).assertDoesNotExist()
    }

    @Test fun keypadSubmitsOnlyCompletePinAndDoesNotGrantCatalogAccess() {
        access.value = AccessState(ProtectionMode.PIN, false, pinLength = 6)
        step.value = SetupStep.COMPLETE
        render()
        "24681".forEach { digit ->
            compose.onNodeWithText(digit.toString()).performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertNull(submittedPin) }
        }
        compose.onNodeWithText("0").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("246810", submittedPin) }
        compose.onNodeWithText(catalog).assertDoesNotExist()
    }

    @Test fun sharedReauthorizationScreenUsesSamePinPadButDifferentRequest() {
        compose.setContent {
            ArcanumTheme {
                AuthenticationScreen(AccessState(ProtectionMode.PIN,true,pinLength=4),
                    false,false,0L,null,false,"Подтверждение","security_current_pin",
                    {submittedPin=it},{},{},onClose={cancelled=true})
            }
        }
        compose.onNodeWithTag("authentication_surface").assertExists()
        compose.onNodeWithTag("security_current_pin").performTextInput("2468")
        compose.runOnIdle{assertEquals("2468",submittedPin)}
        compose.onNodeWithTag(SecurityTags.PIN).assertDoesNotExist()
    }

    @Test fun pendingBiometricHasVisibleCancelActionAndNoCatalog() {
        access.value = AccessState(ProtectionMode.BIOMETRIC_PIN, false, pinLength = 4)
        step.value = SetupStep.COMPLETE
        render(biometricAvailable = true, waiting = true)
        compose.onNodeWithText("Ожидаем подтверждения на устройстве.").assertExists()
        compose.onNodeWithText("Ввести PIN вместо биометрии").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(cancelled) }
        compose.onNodeWithText(catalog).assertDoesNotExist()
    }

    @Test fun unlockedSessionStillRequiresPermissionsStep() {
        access.value = AccessState(ProtectionMode.NONE, true)
        step.value = SetupStep.PERMISSIONS
        render()
        compose.onNodeWithTag(SecurityTags.FINISH).assertExists()
        compose.onNodeWithText(catalog).assertDoesNotExist()
    }

    @Test fun persistenceFailureTakesPriorityOverCompletedWizard() {
        access.value = AccessState(ProtectionMode.NONE, true, persistenceError = true)
        step.value = SetupStep.COMPLETE
        render()
        compose.onNodeWithText(catalog).assertDoesNotExist()
        compose.onNodeWithText("Не удалось открыть настройки защиты").assertExists()
    }
}
