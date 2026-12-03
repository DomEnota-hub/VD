package com.domenota.arcanum.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class SetupStoreTest {
    private lateinit var context: Context
    private val prefs get() = context.getSharedPreferences("arcanum_setup", Context.MODE_PRIVATE)

    @Before fun reset() {
        context = ApplicationProvider.getApplicationContext()
        prefs.edit().clear().commit()
        context.getSharedPreferences("arcanum_access", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "arcanum-access.configured").delete()
    }

    @Test fun welcomeCheckpointSurvivesProcessRecreation() = runBlocking<Unit> {
        val store = SetupStore(context)
        assertEquals(SetupStep.WELCOME, store.step.value)
        store.acceptWelcome()
        assertEquals(SetupStep.PROTECTION, SetupStore(context).step.value)
        assertEquals(mapOf("step" to "PROTECTION"), prefs.all)
    }

    @Test fun explicitNoProtectionStillRequiresWizardCompletion() = runBlocking<Unit> {
        val store = SetupStore(context)
        val access = AccessManager(context)
        assertEquals(EntryScreen.WELCOME, entryScreen(access.state.value, store.step.value))
        store.acceptWelcome()
        assertEquals(EntryScreen.PROTECTION, entryScreen(access.state.value, store.step.value))
        access.configure(ProtectionMode.NONE, access.initialConfigurationPermit())
        store.protectionConfigured(access.state.value)
        assertEquals(EntryScreen.PERMISSIONS, entryScreen(access.state.value, store.step.value))
        // Completion intentionally does not depend on Android granting optional permissions.
        store.finishPermissions(access.state.value)
        assertEquals(EntryScreen.CATALOG, entryScreen(access.state.value, SetupStore(context).step.value))
    }

    @Test fun interruptedCheckpointResumesPermissionsOnlyAfterUnlock() = runBlocking<Unit> {
        val store = SetupStore(context)
        val access = AccessManager(context)
        store.acceptWelcome()
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "2468", "2468")
        // Simulate process death before recording protectionConfigured.
        val restored = AccessManager(context)
        val restoredStore = SetupStore(context)
        assertEquals(EntryScreen.UNLOCK, entryScreen(restored.state.value, restoredStore.step.value))
        assertTrue(restored.unlockWithPin("2468"))
        assertEquals(EntryScreen.PERMISSIONS, entryScreen(restored.state.value, restoredStore.step.value))
        restoredStore.finishPermissions(restored.state.value)
        assertEquals(EntryScreen.CATALOG, entryScreen(restored.state.value, restoredStore.step.value))
        restored.lock()
        assertEquals(EntryScreen.UNLOCK, entryScreen(restored.state.value, restoredStore.step.value))
    }

    @Test fun completedWizardNeverUnlocksConfiguredSession() {
        for (mode in ProtectionMode.entries.filter { it != ProtectionMode.UNCONFIGURED }) {
            for (step in SetupStep.entries) {
                assertEquals(EntryScreen.UNLOCK, entryScreen(AccessState(mode, false), step))
            }
        }
        assertEquals(EntryScreen.PROTECTION,
            entryScreen(AccessState(ProtectionMode.UNCONFIGURED, false), SetupStep.COMPLETE))
    }

    @Test fun persistenceErrorTakesPriorityOverEveryRoute() {
        for (mode in ProtectionMode.entries) {
            for (step in SetupStep.entries) {
                assertEquals(EntryScreen.STORAGE_ERROR,
                    entryScreen(AccessState(mode, true, persistenceError = true), step))
            }
        }
    }

    @Test fun incompleteOrInvalidConfigurationCannotFinishWizard() = runBlocking<Unit> {
        val store = SetupStore(context)
        for (access in listOf(
            AccessState(ProtectionMode.UNCONFIGURED, false),
            AccessState(ProtectionMode.UNCONFIGURED, true),
            AccessState(ProtectionMode.PIN, false),
            AccessState(ProtectionMode.PIN, true, persistenceError = true)
        )) {
            assertTrue(runCatching { store.protectionConfigured(access) }.isFailure)
            assertTrue(runCatching { store.finishPermissions(access) }.isFailure)
            assertEquals(SetupStep.WELCOME, store.step.value)
        }
    }

    @Test fun corruptProgressDoesNotExposeCatalogOrResetProtection() {
        prefs.edit().putString("step", "unknown").commit()
        val restored = SetupStore(context)
        assertEquals(SetupStep.WELCOME, restored.step.value)
        assertEquals(EntryScreen.UNLOCK, entryScreen(AccessState(ProtectionMode.PIN, false), restored.step.value))
        assertEquals(EntryScreen.PERMISSIONS, entryScreen(AccessState(ProtectionMode.PIN, true), restored.step.value))
    }

    @Test fun repeatedWizardCallbacksDoNotRegressCompletedProgress() = runBlocking<Unit> {
        val store = SetupStore(context)
        val configured = AccessState(ProtectionMode.NONE, true)
        store.finishPermissions(configured)
        store.acceptWelcome()
        store.protectionConfigured(configured)
        store.finishPermissions(configured)
        assertEquals(SetupStep.COMPLETE, SetupStore(context).step.value)
        assertEquals(mapOf("step" to "COMPLETE"), prefs.all)
    }
}
