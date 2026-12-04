package com.domenota.arcanum.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64
import java.io.File
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Synthetic test PINs only; never defaults or recovery passwords in the application. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class AccessManagerTest {
    private lateinit var context: Context
    private lateinit var access: AccessManager
    private var now = 1_000L
    private var bioAvailable = true
    private val prefs get() = context.getSharedPreferences("arcanum_access", Context.MODE_PRIVATE)
    private fun manager() = AccessManager(context, nowMillis = { now }, biometricAvailable = { bioAvailable })

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        prefs.edit().clear().commit()
        File(context.filesDir, "arcanum-access.configured").delete()
        now = 1_000L
        bioAvailable = true
        access = manager()
    }
    private suspend fun configurePin(pin: String = "246810") {
        access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), pin, pin)
    }

    @Test fun initialStateDoesNotSilentlyDisableProtection() = runBlocking<Unit> {
        assertEquals(ProtectionMode.UNCONFIGURED, access.state.value.mode)
        assertFalse(access.state.value.unlocked)
        access.unlockWithoutProtection()
        assertFalse(access.state.value.unlocked)
        access.configure(ProtectionMode.NONE, access.initialConfigurationPermit())
        access.lock()
        access.unlockWithoutProtection()
        assertTrue(access.state.value.unlocked)
    }
    @Test fun fourAndSixDigitPinsSurviveManagerRestart() = runBlocking<Unit> {
        for (pin in listOf("2468", "246810")) {
            prefs.edit().clear().commit()
            File(context.filesDir, "arcanum-access.configured").delete()
            access = manager()
            configurePin(pin)
            assertEquals(pin.length, access.state.value.pinLength)
            val restarted = manager()
            assertFalse(restarted.state.value.unlocked)
            assertFalse(restarted.unlockWithPin("9".repeat(pin.length)))
            assertTrue(restarted.unlockWithPin(pin))
        }
    }
    @Test fun storedVerifierIsSaltedPbkdf2AndNeverPlainPin() = runBlocking<Unit> {
        configurePin()
        val firstSalt = prefs.getString("salt", null)!!
        val firstHash = prefs.getString("hash", null)!!
        assertFalse(prefs.all.values.any { it == "246810" })
        val salt = Base64.getDecoder().decode(firstSalt)
        assertEquals(32, salt.size)
        val expected = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec("246810".toCharArray(), salt, 210_000, 256)).encoded
        assertArrayEquals(expected, Base64.getDecoder().decode(firstHash))
        val permit = access.authorizeConfigurationWithPin("246810")!!
        access.configure(ProtectionMode.PIN, permit, "246810", "246810")
        assertNotEquals(firstSalt, prefs.getString("salt", null))
        assertNotEquals(firstHash, prefs.getString("hash", null))
    }
    @Test fun invalidPinOrConfirmationNeverEnablesProtection() = runBlocking<Unit> {
        for (pin in listOf("12", "12345", "1234567", "１２３４")) {
            try {
                access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), pin, pin)
                fail("Invalid PIN accepted")
            } catch (_: IllegalArgumentException) { }
            assertEquals(ProtectionMode.UNCONFIGURED, access.state.value.mode)
        }
        try {
            access.configure(ProtectionMode.PIN, access.initialConfigurationPermit(), "246810", "246811")
            fail("Mismatched confirmation accepted")
        } catch (_: IllegalArgumentException) { }
        assertEquals(ProtectionMode.UNCONFIGURED, access.state.value.mode)
    }
    @Test fun fiveFailuresBlockForThirtySecondsAcrossRestart() = runBlocking<Unit> {
        configurePin()
        access.lock()
        repeat(5) { assertFalse(access.unlockWithPin("000000")) }
        assertEquals(30_000L, access.remainingBlockMillis())
        val restarted = manager()
        assertFalse(restarted.unlockWithPin("246810"))
        now = 31_000L
        assertTrue(restarted.unlockWithPin("246810"))
        assertEquals(0L, restarted.remainingBlockMillis())
        assertEquals(0, prefs.getInt("attempts", 0))
    }
    @Test fun lostPreferencesAfterConfigurationCannotReopenInitialSetup() = runBlocking<Unit> {
        configurePin()
        prefs.edit().clear().commit()
        val restarted = manager()
        assertEquals(ProtectionMode.PIN, restarted.state.value.mode)
        assertFalse(restarted.state.value.unlocked)
        assertThrows(IllegalStateException::class.java) { restarted.initialConfigurationPermit() }
        assertFalse(restarted.unlockWithPin("246810"))
    }
    @Test fun reservedUnconfiguredValueCannotResetExistingProtection() = runBlocking<Unit> {
        configurePin()
        prefs.edit().putString("mode", "UNCONFIGURED").commit()
        val restarted = manager()
        assertEquals(ProtectionMode.PIN, restarted.state.value.mode)
        assertFalse(restarted.state.value.unlocked)
        assertThrows(IllegalStateException::class.java) { restarted.initialConfigurationPermit() }
    }
    @Test fun malformedStoredModeFailsClosedInsteadOfReopeningSetup() = runBlocking<Unit> {
        prefs.edit().putString("mode", "invalid-mode").commit()
        access = manager()
        assertEquals(ProtectionMode.PIN, access.state.value.mode)
        assertFalse(access.state.value.unlocked)
        assertThrows(IllegalStateException::class.java) { access.initialConfigurationPermit() }
        assertFalse(access.unlockWithPin("246810"))
    }
    @Test fun changingProtectionRequiresCurrentAuthenticationAndConsumesPermit() = runBlocking<Unit> {
        val initial = access.initialConfigurationPermit()
        access.configure(ProtectionMode.PIN, initial, "246810", "246810")
        try { access.configure(ProtectionMode.NONE, initial); fail("Used initial permit accepted") }
        catch (_: IllegalStateException) { }
        assertNull(access.authorizeConfigurationWithPin("000000"))
        val permit = access.authorizeConfigurationWithPin("246810")!!
        access.configure(ProtectionMode.NONE, permit)
        assertEquals(ProtectionMode.NONE, access.state.value.mode)
        try { access.configure(ProtectionMode.PIN, permit, "246810", "246810"); fail("Permit reused") }
        catch (_: IllegalStateException) { }
        assertEquals(ProtectionMode.NONE, access.state.value.mode)
    }
    @Test fun lockingInvalidatesConfigurationPermit() = runBlocking<Unit> {
        configurePin()
        val permit = access.authorizeConfigurationWithPin("246810")!!
        access.lock()
        try { access.configure(ProtectionMode.NONE, permit); fail("Stale permit accepted") }
        catch (_: IllegalStateException) { }
        assertEquals(ProtectionMode.PIN, access.state.value.mode)
        assertFalse(access.state.value.unlocked)
    }
    @Test fun configurationPermitExpiresInsteadOfGrantingIndefiniteDowngrade() = runBlocking<Unit> {
        configurePin()
        val permit = access.authorizeConfigurationWithPin("246810")!!
        now += 60_001L
        try { access.configure(ProtectionMode.NONE, permit); fail("Expired permit accepted") }
        catch (_: IllegalStateException) { }
        assertEquals(ProtectionMode.PIN, access.state.value.mode)
    }
    @Test fun combinedModeAcceptsEitherPinOrBiometric() = runBlocking<Unit> {
        access.configure(ProtectionMode.BIOMETRIC_PIN, access.initialConfigurationPermit(), "246810", "246810")
        access.lock()
        val challenge = access.beginBiometricAuthentication()!!
        assertTrue(access.completeBiometricAuthentication(challenge).accepted)
        assertTrue(access.state.value.unlocked)
        access.lock()
        assertTrue(access.unlockWithPin("246810"))
    }
    @Test fun unavailableBiometricsCannotConfigureAndCombinedModeRetainsPinFallback() = runBlocking<Unit> {
        bioAvailable = false
        try { access.configure(ProtectionMode.BIOMETRIC, access.initialConfigurationPermit()); fail("Unavailable biometric mode accepted") }
        catch (_: IllegalArgumentException) { }
        assertEquals(ProtectionMode.UNCONFIGURED, access.state.value.mode)
        bioAvailable = true
        access.configure(ProtectionMode.BIOMETRIC_PIN, access.initialConfigurationPermit(), "246810", "246810")
        bioAvailable = false
        access.lock()
        assertNull(access.beginBiometricAuthentication())
        assertTrue(access.unlockWithPin("246810"))
    }
    @Test fun cancelledAndStaleBiometricCallbacksCannotUnlock() = runBlocking<Unit> {
        access.configure(ProtectionMode.BIOMETRIC, access.initialConfigurationPermit())
        access.lock()
        val first = access.beginBiometricAuthentication()!!
        access.cancelBiometricAuthentication(first)
        assertFalse(access.completeBiometricAuthentication(first).accepted)
        val second = access.beginBiometricAuthentication()!!
        access.lock()
        assertFalse(access.completeBiometricAuthentication(second).accepted)
        assertFalse(access.state.value.unlocked)
    }
    @Test fun biometricCanReauthorizeSettingsButPinModeCannotUseIt() = runBlocking<Unit> {
        access.configure(ProtectionMode.BIOMETRIC_PIN, access.initialConfigurationPermit(), "246810", "246810")
        val challenge = access.beginBiometricAuthentication(forConfiguration = true)!!
        val result = access.completeBiometricAuthentication(challenge)
        assertTrue(result.accepted)
        access.configure(ProtectionMode.PIN, result.configurationPermit!!, "135790", "135790")
        access.lock()
        assertNull(access.beginBiometricAuthentication())
        assertFalse(access.unlockWithPin("246810"))
        assertTrue(access.unlockWithPin("135790"))
    }
    @Test fun processRestartCannotReusePreviousConfigurationPermit() = runBlocking<Unit> {
        configurePin()
        val permit = access.authorizeConfigurationWithPin("246810")!!
        val restarted = manager()
        assertTrue(restarted.unlockWithPin("246810"))
        try { restarted.configure(ProtectionMode.NONE, permit); fail("Foreign permit accepted") }
        catch (_: IllegalStateException) { }
        assertEquals(ProtectionMode.PIN, restarted.state.value.mode)
    }
    @Test fun delayedPinResultCannotUndoLaterLock() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        access = AccessManager(context, { now }, { bioAvailable }, dispatcher)
        configurePin()
        access.lock()
        val pending = async(dispatcher) { access.unlockWithPin("246810") }
        launch(dispatcher) { access.lock() }
        advanceUntilIdle()
        assertFalse(pending.await())
        assertFalse(access.state.value.unlocked)
    }
    @Test fun verifiedPinPublishesOnCallerAndCannotUndoLockDuringHandoff() = runBlocking<Unit> {
        configurePin()
        val caller = TestCoroutineScheduler()
        val worker = TestCoroutineScheduler()
        val manager = AccessManager(context, { now }, { bioAvailable }, StandardTestDispatcher(worker))
        val scope = CoroutineScope(StandardTestDispatcher(caller))

        val stale = scope.async { manager.unlockWithPin("246810") }
        caller.runCurrent()
        worker.runCurrent()
        assertFalse("Worker must not publish the unlock", manager.state.value.unlocked)
        manager.lock()
        caller.runCurrent()
        assertFalse(stale.await())
        assertFalse(manager.state.value.unlocked)

        val fresh = scope.async { manager.unlockWithPin("246810") }
        caller.runCurrent()
        worker.runCurrent()
        assertFalse(manager.state.value.unlocked)
        caller.runCurrent()
        assertTrue(fresh.await())
        assertTrue(manager.state.value.unlocked)
    }

    @Test fun lockingDuringConfigurationCannotDisableProtection() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        access = AccessManager(context, { now }, { bioAvailable }, dispatcher)
        configurePin()
        val permit = access.authorizeConfigurationWithPin("246810")!!
        val pending = async(dispatcher) { runCatching { access.configure(ProtectionMode.NONE, permit) } }
        launch(dispatcher) { access.lock() }
        advanceUntilIdle()
        assertTrue(pending.await().isFailure)
        assertEquals(ProtectionMode.PIN, access.state.value.mode)
        assertFalse(access.state.value.unlocked)
    }
}
