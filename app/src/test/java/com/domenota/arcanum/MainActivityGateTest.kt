package com.domenota.arcanum

import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowSQLiteConnection
import java.io.File

/** Real Activity, kernel, setup store and Room; not an OS biometric/provider test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w411dp-h731dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MainActivityGateTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var app: ArcanumApplication
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun preparePrivateCatalog() = runBlocking {
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options")) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(app.filesDir, "arcanum-access.configured").delete()
        val access = AccessManager(app)
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "246810", "246810")
        SetupStore(app).finishPermissions(access.state.value)
        app.catalog.mediaDao().insert(MediaEntity("gate-fixture", "IMAGE", "gate-fixture.bin",
            "Синтетическая запись", "fixture.jpg", "image/jpeg", 1L, 100L))
    }

    @After fun close() {
        scenario?.close()
        if (::app.isInitialized) app.catalog.close()
    }

    private fun launch() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun unlock() {
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library_item_gate-fixture").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun actualEntryHidesRoomCatalogUntilRealPinVerification() {
        launch()
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        compose.onNodeWithContentDescription("Открыть меню").assertDoesNotExist()
        scenario!!.onActivity {
            assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("111111")
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Неверный PIN-код.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        unlock()
        compose.onNodeWithContentDescription("Открыть меню").assertExists()
    }

    @Test fun captureSwitchAppliesToLockedScreenAndFullAccessChange() {
        launch()
        unlock()
        compose.onNodeWithContentDescription("Открыть меню").performClick()
        compose.onNode(hasText("Настройки") and hasClickAction()).performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.onNode(hasText("Безопасность") and hasClickAction()).performScrollTo().performClick()
        val capture = compose.onNodeWithContentDescription("Разрешить скриншоты и запись экрана")
        capture.performScrollTo().assertIsDisplayed().assertIsEnabled().assertIsOff()
            .performSemanticsAction(SemanticsActions.OnClick) { assertTrue(it()) }
        compose.waitUntil(15_000) {
            !SecurityOptionsStore(app).read().blockScreenshots
        }
        capture.assertIsOn()
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) }

        compose.onNodeWithText("Изменить способ доступа").performScrollTo().performClick()
        val pin=compose.onNodeWithTag("security_current_pin")
        pin.assertIsDisplayed().performTextInput("246810")
        compose.waitUntil(15_000){compose.onAllNodesWithTag("new_access_screen").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Назад к настройкам").assertDoesNotExist()
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) }
        compose.onNodeWithText("Отмена").assertIsDisplayed().performClick()
        compose.onNodeWithText("Заблокировать").performScrollTo().performClick()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0) }

        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.onActivity { assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) }
    }

    @Test fun backgroundAndColdActivityRequirePinAgain() {
        launch()
        unlock()
        scenario!!.moveToState(Lifecycle.State.CREATED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
        unlock()
        scenario!!.close()
        launch()
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
    }

    @Test fun userLeaveHintThenQuickResumeLocksEvenWithoutStop() {
        launch()
        unlock()
        scenario!!.onActivity {
            InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(it)
        }
        // Actual CI29 HOME/return had pause/resume with no onStop.
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
    }

    @Test fun pauseWithoutUserLeaveHintDoesNotFalselyLockOwnedDialogReturn() {
        launch()
        unlock()
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag("library_item_gate-fixture").assertExists()
        compose.onNodeWithTag(SecurityTags.PIN).assertDoesNotExist()
    }

    @Test fun configurationRecreationKeepsAuthorizedSession() {
        launch()
        unlock()
        scenario!!.recreate()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag("library_item_gate-fixture").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(SecurityTags.PIN).assertDoesNotExist()
    }
}
