package com.domenota.arcanum

import android.Manifest
import android.content.Context
import android.content.Intent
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
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowSQLiteConnection
import java.io.File

/** Real unfinished wizard fixture, not a completed wizard with preferences changed behind a live store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ru-w411dp-h731dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MainActivityPermissionGateTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var app: ArcanumApplication
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun prepare() = runBlocking {
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options"))
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "arcanum-access.configured").delete()
        val manager = AccessManager(app)
        val setup = SetupStore(app)
        setup.acceptWelcome()
        manager.configure(ProtectionMode.PIN, manager.initialConfigurationPermit(), "246810", "246810")
        setup.protectionConfigured(manager.state.value) // Deliberately unfinished permissions step.
        app.accessManager.lock()
        app.catalog.mediaDao().insert(MediaEntity("gate-fixture", "IMAGE", "gate-fixture.bin",
            "Синтетическая запись", "fixture.jpg", "image/jpeg", 1L, 100L))
        shadowOf(app).denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED, Manifest.permission.POST_NOTIFICATIONS)
        // Android grants this manifest-declared AndroidX signature permission to the real APK.
        shadowOf(app).grantPermissions(app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
    }

    @After fun close() { scenario?.close(); app.catalog.close() }

    private fun permissionRoundTrip(ownHint: Boolean) {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(SecurityTags.PIN).performTextInput("246810")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Предоставить разрешения").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Предоставить разрешения").performScrollTo().performClick()
        scenario!!.onActivity {
            assertNotNull(shadowOf(it).lastRequestedPermission)
            if (ownHint) InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(it)
        }
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("Завершить настройку").assertExists()
        compose.onNodeWithTag(SecurityTags.PIN).assertDoesNotExist()
        compose.onNodeWithTag("library_item_gate-fixture").assertDoesNotExist()
        // A pending result must not exempt the next ordinary HOME, with or without an earlier hint.
        scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnUserLeaving(it) }
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
        compose.onNodeWithText("Завершить настройку").assertDoesNotExist()
    }

    @Test fun ownPermissionHintDoesNotLockButNextUserDepartureDoes() = permissionRoundTrip(true)
    @Test fun noHintPermissionReturnDoesNotLeaveAnExemptionForNextHome() = permissionRoundTrip(false)
}
