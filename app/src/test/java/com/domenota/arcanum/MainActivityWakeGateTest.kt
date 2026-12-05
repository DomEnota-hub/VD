package com.domenota.arcanum

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSQLiteConnection
import org.robolectric.shadows.ShadowViewRootImpl
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Real Activity/PIN with synthetic system power/focus events; no physical-device claim. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], qualifiers = "ru-w411dp-h731dp")
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MainActivityWakeGateTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var app: ArcanumApplication
    private lateinit var vm: SecurityViewModel
    private lateinit var power: PowerManager
    private lateinit var keyguard: KeyguardManager
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun prepare() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options"))
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        File(app.filesDir, "arcanum-access.configured").delete()
        val access = AccessManager(app)
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "246810", "246810")
        SetupStore(app).finishPermissions(access.state.value)
        app.accessManager.lock()
        ShadowSQLiteConnection.setDefaultJournalMode("TRUNCATE")
        app.catalog.mediaDao().insert(MediaEntity("wake-fixture", "IMAGE", "wake-fixture.bin",
            "Синтетическая запись", "fixture.jpg", "image/jpeg", 1L, 100L))
        shadowOf(app).grantPermissions(app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        power = app.getSystemService(PowerManager::class.java)
        keyguard = app.getSystemService(KeyguardManager::class.java)
        shadowOf(power).setIsInteractive(true)
        shadowOf(keyguard).setKeyguardLocked(false)
    }
    @After fun close() { scenario?.close(); app.catalog.close() }

    private fun launchAndUnlock() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        compose.waitUntil(15_000) { compose.onAllNodesWithTag(SecurityTags.PIN).fetchSemanticsNodes().isNotEmpty() }
        scenario!!.onActivity {
            power = it.getSystemService(PowerManager::class.java)
            keyguard = it.getSystemService(KeyguardManager::class.java)
            setWindowFocus(it, true)
            vm = ViewModelProvider(it)[SecurityViewModel::class.java]
        }
        unlock()
    }
    private fun setWindowFocus(activity: MainActivity, focused: Boolean) {
        val root = ReflectionHelpers.callInstanceMethod<Any>(activity.window.decorView, "getViewRootImpl")
        Shadow.extract<ShadowViewRootImpl>(root).callWindowFocusChanged(focused)
        // ViewRootImpl delivers focus via its main-thread handler. In PAUSED
        // Robolectric the event is queued, not an immediate AttachInfo update.
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Fixture must actually change window focus", focused, activity.hasWindowFocus())
    }

    private fun unlock() {
        // Keep lifecycle tests on the established editable PIN path. The pad is
        // exercised separately by SecuritySurfaceTest. A raw VM predicate does
        // not synchronize the Compose host; poll the actual semantics instead.
        compose.runOnIdle {
            assertTrue("Foreground must permit PIN submission", vm.foreground)
            assertFalse("PIN must still be required", vm.access.value.unlocked)
        }
        compose.onNodeWithTag(SecurityTags.PIN).assertIsEnabled().performTextInput("246810")
        try {
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("library_item_wake-fixture").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            val state = compose.runOnIdle {
                "foreground=${vm.foreground}, unlocked=${vm.access.value.unlocked}, busy=${vm.busy}, hasError=${vm.error != null}"
            }
            throw AssertionError("PIN-to-library timeout: $state", timeout)
        }
        compose.runOnIdle {
            assertTrue("Catalog requires authenticated foreground", vm.foreground && vm.access.value.unlocked)
            assertFalse("Authentication must have completed", vm.busy)
        }
    }
    private fun signal(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }
    private fun off() {
        shadowOf(power).setIsInteractive(false)
        signal(Intent.ACTION_SCREEN_OFF)
        assertFalse(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        compose.onNodeWithTag("library_item_wake-fixture").assertDoesNotExist()
        compose.onNodeWithTag(SecurityTags.PIN).assertExists()
    }

    @Test fun quickWakeWithoutPauseOrResumeRestoresPinInputButNotAuthorization() {
        launchAndUnlock()
        off()
        shadowOf(power).setIsInteractive(true)
        signal(Intent.ACTION_SCREEN_ON)
        assertEquals(Lifecycle.State.RESUMED, scenario!!.state)
        assertTrue(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        compose.onNodeWithTag("library_item_wake-fixture").assertDoesNotExist()
        unlock()
    }

    @Test fun wakeBehindDeviceKeyguardWaitsForUserPresentAndStillRequiresAppPin() {
        launchAndUnlock()
        off()
        shadowOf(keyguard).setKeyguardLocked(true)
        shadowOf(power).setIsInteractive(true)
        signal(Intent.ACTION_SCREEN_ON)
        assertFalse(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        shadowOf(keyguard).setKeyguardLocked(false)
        signal(Intent.ACTION_USER_PRESENT)
        assertTrue(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        unlock()
    }

    @Test fun wakeWithoutWindowFocusWaitsForActualFocus() {
        launchAndUnlock()
        off()
        scenario!!.onActivity { setWindowFocus(it, false) }
        shadowOf(power).setIsInteractive(true)
        signal(Intent.ACTION_SCREEN_ON)
        signal(Intent.ACTION_USER_PRESENT)
        assertFalse(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        scenario!!.onActivity { setWindowFocus(it, true) }
        compose.waitForIdle()
        assertTrue(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        compose.onNodeWithTag("library_item_wake-fixture").assertDoesNotExist()
        unlock()
    }

    @Test fun pendingWakeCannotPromoteStoppedActivity() {
        launchAndUnlock()
        off()
        scenario!!.moveToState(Lifecycle.State.CREATED)
        shadowOf(power).setIsInteractive(true)
        signal(Intent.ACTION_SCREEN_ON)
        signal(Intent.ACTION_USER_PRESENT)
        assertFalse(vm.foreground)
        assertFalse(vm.access.value.unlocked)
        assertNull(vm.authorizeImport("new-run", app.importPermits))
    }

    @Test fun powerBroadcastCannotPromoteStoppedActivityEvenDuringUnlockedGrace() = runBlocking {
        SecurityOptionsStore(app).write(SecurityOptions(lockDelayMillis = 900_000L))
        launchAndUnlock()
        scenario!!.moveToState(Lifecycle.State.CREATED)
        assertFalse(vm.foreground)
        assertTrue(vm.access.value.unlocked)
        signal(Intent.ACTION_SCREEN_ON)
        signal(Intent.ACTION_USER_PRESENT)
        assertFalse(vm.foreground)
        assertNull(vm.authorizeImport("new-run", app.importPermits))
    }
}
