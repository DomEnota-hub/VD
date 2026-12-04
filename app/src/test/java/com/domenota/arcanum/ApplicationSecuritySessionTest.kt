package com.domenota.arcanum

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Two real default controllers must not retain independent unlocked sessions. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class ApplicationSecuritySessionTest {
    private lateinit var app: ArcanumApplication
    private val owners = mutableListOf<ViewModelStoreOwner>()

    @Before fun setup() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options")) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(app.filesDir, "arcanum-access.configured").delete()
        val manager = AccessManager(app)
        manager.configure(ProtectionMode.PIN, manager.initialConfigurationPermit(), "246810", "246810")
        SetupStore(app).finishPermissions(manager.state.value)
        // Use real time for the actual PBKDF2 dispatcher; no simulated authentication callback.
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After fun cleanup() {
        owners.forEach { it.viewModelStore.clear() }
        Dispatchers.resetMain()
    }

    private fun controller(): SecurityViewModel {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        owners += owner
        return ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(app))[SecurityViewModel::class.java]
    }

    private suspend fun unlock(vm: SecurityViewModel) {
        vm.unlockPin("246810")
        withTimeout(10_000L) {
            vm.access.first { it.unlocked }
            while (vm.busy) delay(1L)
        }
    }

    @Test fun importRunRequiresRealForegroundGateAndNeverUnlocksUi() = runBlocking {
        SecurityOptionsStore(app).write(SecurityOptions(lockDelayMillis = 900_000L))
        val vm = controller()
        val permits = ImportRunPermits({
            com.domenota.arcanum.security.entryScreen(vm.access.value, vm.setup.value) ==
                com.domenota.arcanum.security.EntryScreen.CATALOG
        }, { 1_000L })
        assertNull(vm.authorizeImport("one", permits))
        vm.enterForeground(true)
        assertNull(vm.authorizeImport("one", permits)) // real PIN has not been entered.
        unlock(vm)
        val confirmed = requireNotNull(vm.authorizeImport("one", permits))
        vm.leaveForeground()
        assertTrue(vm.access.value.unlocked) // selected grace interval is still active.
        assertNull(vm.authorizeImport("two", permits)) // grace is not a new foreground action.
        assertTrue(permits.take("one", confirmed)) // confirmed import may start in background.
        vm.enterForeground(true)
        vm.beginChange()
        assertEquals(ChangeStage.VERIFY_CURRENT, vm.changeStage)
        assertNull(vm.authorizeImport("two", permits))
        vm.manualLock()
        assertFalse(vm.access.value.unlocked)
        assertFalse(permits.take("one", confirmed))
        assertNull(vm.authorizeImport("two", permits))
        assertFalse(vm.access.value.unlocked)
    }

    @Test fun destroyingControllerCannotRetainUnlockedProcessAfterTimeoutJobIsCancelled() = runBlocking {
        SecurityOptionsStore(app).write(SecurityOptions(lockDelayMillis = 900_000L))
        val first = controller()
        first.enterForeground(true)
        unlock(first)
        first.leaveForeground()
        assertTrue(first.access.value.unlocked) // the chosen grace interval is active
        val retainedState = first.access
        owners.single().viewModelStore.clear()
        // Destroying the controller also cancels its timeout coroutine. A new
        // Activity in a retained process must not inherit an unbounded session.
        assertFalse(retainedState.value.unlocked)
    }

    @Test fun manualLockRevokesEveryControllerInTheApplication() = runBlocking {
        val first = controller()
        val second = controller()
        first.enterForeground(true)
        second.enterForeground(true)
        assertFalse(first.access.value.unlocked)
        assertFalse(second.access.value.unlocked)
        unlock(first)
        // A separate Activity/controller must observe the same application session.
        assertTrue(second.access.value.unlocked)
        second.manualLock()
        assertFalse(second.access.value.unlocked)
        assertFalse(first.access.value.unlocked)
    }
}
