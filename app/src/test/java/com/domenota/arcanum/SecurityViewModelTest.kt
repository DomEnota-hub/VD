package com.domenota.arcanum

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.entryScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Real kernel + wizard store; synthetic callback tests are not physical biometric tests. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SecurityViewModelTest {
    private lateinit var app: Application
    private var now = 1000L

    @Before fun reset() {
        app = ApplicationProvider.getApplicationContext()
        for (name in listOf("arcanum_access", "arcanum_setup", "arcanum_security_options")) {
            app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(app.filesDir, "arcanum-access.configured").delete()
        now = 1000L
    }

    private fun configured(mode: ProtectionMode): Pair<AccessManager, SetupStore> {
        val manager = AccessManager(app, biometricAvailable = { true })
        val setup = SetupStore(app)
        runBlocking {
            setup.acceptWelcome()
            val pin = if (mode.hasPin) "2468" else null
            manager.configure(mode, manager.initialConfigurationPermit(), pin, pin)
            setup.protectionConfigured(manager.state.value)
            setup.finishPermissions(manager.state.value)
        }
        return manager to setup
    }

    @Test fun expiredBackgroundIntervalLocksBeforeForegroundCatalog() = runTest {
        val (manager, setup) = configured(ProtectionMode.PIN)
        val options = SecurityOptionsStore(app)
        options.write(SecurityOptions(lockDelayMillis = 15_000L))
        val main = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(main)
        val vm = SecurityViewModel(app, manager, setup, options) { now }
        try {
            vm.enterForeground(true)
            vm.leaveForeground()
            now += 14_999
            vm.enterForeground(true)
            assertTrue(manager.state.value.unlocked)
            vm.leaveForeground()
            now += 15_000
            vm.enterForeground(true)
            assertFalse(manager.state.value.unlocked)
            assertEquals(EntryScreen.UNLOCK, entryScreen(vm.access.value, vm.setup.value))
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }

    @Test fun screenOffOverridesLongTimeoutAndRejectsLateBiometricCallback() = runTest {
        val (manager, setup) = configured(ProtectionMode.BIOMETRIC_PIN)
        val options = SecurityOptionsStore(app)
        options.write(SecurityOptions(lockDelayMillis = 900_000L))
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SecurityViewModel(app, manager, setup, options) { now }
        try {
            vm.enterForeground(true)
            vm.manualLock()
            assertTrue(vm.requestBiometric())
            assertTrue(vm.screenOff())
            vm.enterForeground(true)
            assertFalse(vm.requestBiometric()) // no overlap with cancelled prompt
            vm.biometricSucceeded() // stale callback must not re-open the session
            assertFalse(manager.state.value.unlocked)
            assertFalse(vm.promptCancelling)
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }

    @Test fun cancelledPromptLeavesPinPathEnabledAndBlocksOverlappingPrompts() = runTest {
        val (manager, setup) = configured(ProtectionMode.BIOMETRIC_PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SecurityViewModel(app, manager, setup, SecurityOptionsStore(app)) { now }
        try {
            vm.enterForeground(true)
            vm.manualLock()
            assertTrue(vm.requestBiometric())
            vm.screenOff()
            vm.enterForeground(true)
            assertFalse(vm.busy)
            assertTrue(vm.promptCancelling)
            assertFalse(vm.requestBiometric())
            vm.biometricEnded(false)
            assertFalse(vm.promptCancelling)
            assertFalse(manager.state.value.unlocked)
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }

    @Test fun cancelInvisibleUnlockPromptDoesNotAcceptLateSuccessOrAutoRetry() = runTest {
        val (manager, setup) = configured(ProtectionMode.BIOMETRIC_PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SecurityViewModel(app, manager, setup, SecurityOptionsStore(app)) { now }
        try {
            vm.enterForeground(true)
            vm.manualLock()
            assertTrue(vm.requestBiometric(automatic = true))
            assertTrue(vm.unlockPromptWaiting)
            assertTrue(vm.cancelUnlockPrompt())
            assertFalse(vm.unlockPromptWaiting)
            assertFalse(vm.busy)
            assertTrue(vm.promptCancelling)
            assertFalse(vm.requestBiometric())
            vm.biometricSucceeded()
            assertFalse(manager.state.value.unlocked)
            assertFalse(vm.requestBiometric(automatic = true))
            assertTrue(vm.requestBiometric())
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }

    @Test fun cancelledReauthorizationCannotGrantConfigurationPermit() = runTest {
        val (manager,setup)=configured(ProtectionMode.BIOMETRIC_PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm=SecurityViewModel(app,manager,setup,SecurityOptionsStore(app)){now}
        try {
            vm.enterForeground(true)
            vm.beginChange()
            assertTrue(vm.authorizeChangeBiometric())
            assertTrue(vm.reauthorizationPromptWaiting)
            assertTrue(vm.cancelReauthorizationPrompt())
            assertFalse(vm.reauthorizationPromptWaiting)
            assertFalse(vm.busy)
            assertFalse(vm.authorizeChangeBiometric())
            vm.biometricSucceeded()
            assertEquals(ChangeStage.VERIFY_CURRENT,vm.changeStage)
            assertFalse(vm.applyChange(ProtectionMode.NONE,null,null))
            assertEquals(ProtectionMode.BIOMETRIC_PIN,manager.state.value.mode)
        }finally{vm.invalidateSession();Dispatchers.resetMain()}
    }

    @Test fun modeChangeCannotStartBeforeCurrentMethodIsVerified() = runTest {
        val (manager, setup) = configured(ProtectionMode.PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SecurityViewModel(app, manager, setup, SecurityOptionsStore(app)) { now }
        try {
            vm.enterForeground(true)
            vm.beginChange()
            assertEquals(ChangeStage.VERIFY_CURRENT, vm.changeStage)
            assertFalse(vm.applyChange(ProtectionMode.NONE, null, null))
            assertEquals(ProtectionMode.PIN, manager.state.value.mode)
            vm.cancelChange()
            assertEquals(ChangeStage.CLOSED, vm.changeStage)
            assertEquals(ProtectionMode.PIN, manager.state.value.mode)
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }

    @Test fun permissionCallbackCannotUnlockOrCompleteWizard() = runTest {
        val manager = AccessManager(app)
        val setup = SetupStore(app)
        runBlocking {
            manager.configure(ProtectionMode.PIN, manager.initialConfigurationPermit(), "2468", "2468")
            setup.protectionConfigured(manager.state.value)
        }
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = SecurityViewModel(app, manager, setup, SecurityOptionsStore(app)) { now }
        try {
            vm.enterForeground(true)
            assertTrue(vm.beginPermissions())
            vm.screenOff()
            vm.permissionsEnded()
            assertFalse(manager.state.value.unlocked)
            assertEquals(EntryScreen.UNLOCK, entryScreen(vm.access.value, vm.setup.value))
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }
    @Test fun wrongPinCannotChangeModeAndCorrectPinCan() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manager = AccessManager(app, biometricAvailable = { true }, cryptoDispatcher = dispatcher)
        val setup = SetupStore(app)
        manager.configure(ProtectionMode.PIN, manager.initialConfigurationPermit(), "2468", "2468")
        setup.finishPermissions(manager.state.value)
        Dispatchers.setMain(dispatcher)
        val vm = SecurityViewModel(app, manager, setup, SecurityOptionsStore(app)) { now }
        try {
            vm.enterForeground(true)
            vm.beginChange()
            vm.authorizeChangePin("9999")
            advanceUntilIdle()
            assertEquals(ChangeStage.VERIFY_CURRENT, vm.changeStage)
            assertEquals(ProtectionMode.PIN, manager.state.value.mode)
            vm.authorizeChangePin("2468")
            advanceUntilIdle()
            assertEquals(ChangeStage.SELECT_NEW, vm.changeStage)
            vm.applyChange(ProtectionMode.NONE, null, null)
            advanceUntilIdle()
            assertEquals(ProtectionMode.NONE, manager.state.value.mode)
            assertEquals(ChangeStage.CLOSED, vm.changeStage)
        } finally { vm.invalidateSession(); Dispatchers.resetMain() }
    }
    @Test fun matchingImportDialogReturnResumesExistingSessionButNeverAuthorizesWhileAway()=runTest{
        val (manager,setup)=configured(ProtectionMode.PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm=SecurityViewModel(app,manager,setup,SecurityOptionsStore(app)){now}
        try{
            vm.enterForeground(true)
            assertTrue(vm.beginImportDialog("documents"))
            assertFalse(vm.beginImportDialog("other"))
            assertTrue(vm.suspendForImportDialog(true))
            assertTrue(vm.suspendForImportDialog(false))
            assertFalse(vm.foreground)
            assertTrue(manager.state.value.unlocked)
            vm.importDialogResult("documents")
            vm.finishImportDialogResume()
            vm.enterForeground(true)
            assertTrue(vm.foreground && manager.state.value.unlocked)
            assertFalse(vm.hasImportDialog)
            vm.leaveForeground()
            assertFalse(manager.state.value.unlocked)
        }finally{vm.invalidateSession();Dispatchers.resetMain()}
    }

    @Test fun unmatchedResultAndOrdinaryReturnCannotReuseImportException()=runTest{
        val (manager,setup)=configured(ProtectionMode.PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm=SecurityViewModel(app,manager,setup,SecurityOptionsStore(app)){now}
        try{
            vm.enterForeground(true)
            assertTrue(vm.beginImportDialog("documents"))
            assertTrue(vm.suspendForImportDialog(true))
            vm.importDialogResult("move_system")
            vm.finishImportDialogResume()
            vm.enterForeground(true)
            assertFalse(manager.state.value.unlocked)
            assertFalse(vm.beginImportDialog("documents"))
            vm.importDialogResult("documents")
            assertFalse(manager.state.value.unlocked)
        }finally{vm.invalidateSession();Dispatchers.resetMain()}
    }

    @Test fun screenOffAndExpiredImportRequestNeverRestoreUnlockedSession()=runTest{
        val (manager,setup)=configured(ProtectionMode.PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm=SecurityViewModel(app,manager,setup,SecurityOptionsStore(app)){now}
        try{
            vm.enterForeground(true)
            assertTrue(vm.beginImportDialog("documents"))
            assertTrue(vm.suspendForImportDialog(false))
            vm.screenOff()
            vm.importDialogResult("documents")
            vm.finishImportDialogResume()
            vm.enterForeground(true)
            assertFalse(manager.state.value.unlocked)
            assertTrue(manager.unlockWithPin("2468"))
            assertTrue(vm.beginImportDialog("documents"))
            assertTrue(vm.suspendForImportDialog(false))
            now+=300_000L
            vm.importDialogResult("documents")
            vm.finishImportDialogResume()
            vm.enterForeground(true)
            assertFalse(manager.state.value.unlocked)
        }finally{vm.invalidateSession();Dispatchers.resetMain()}
    }

    @Test fun secondUserDepartureRevokesPendingImportException()=runTest{
        val (manager,setup)=configured(ProtectionMode.PIN)
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm=SecurityViewModel(app,manager,setup,SecurityOptionsStore(app)){now}
        try{
            vm.enterForeground(true)
            assertTrue(vm.beginImportDialog("documents"))
            assertTrue(vm.suspendForImportDialog(true))
            assertFalse(vm.suspendForImportDialog(true))
            vm.leaveForeground()
            vm.importDialogResult("documents")
            vm.finishImportDialogResume()
            vm.enterForeground(true)
            assertFalse(manager.state.value.unlocked)
        }finally{vm.invalidateSession();Dispatchers.resetMain()}
    }

}
