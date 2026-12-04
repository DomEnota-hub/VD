package com.domenota.arcanum.security

import android.content.Context
import android.content.SharedPreferences
import androidx.biometric.BiometricManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.IOException
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class ProtectionMode {
    UNCONFIGURED, NONE, PIN, BIOMETRIC, BIOMETRIC_PIN;
    val hasPin get() = this == PIN || this == BIOMETRIC_PIN
    val hasBiometric get() = this == BIOMETRIC || this == BIOMETRIC_PIN
    val isProtected get() = hasPin || hasBiometric
}

data class AccessState(
    val mode: ProtectionMode,
    val unlocked: Boolean,
    val pinLength: Int = 6,
    val persistenceError: Boolean = false
)
class ConfigurationPermit internal constructor(
    internal val nonce: String, internal val revision: Long, internal val issuedAt: Long
)
class BiometricChallenge internal constructor(
    internal val nonce: String, internal val revision: Long, internal val forConfiguration: Boolean
)
data class BiometricResult(val accepted: Boolean, val configurationPermit: ConfigurationPermit? = null)

/**
 * PIN verifier/throttle adapted from ML PrivateAccessManager, commit
 * 7f72377bd6c7be8d2264d8825a19350246047de5. Authorization stays process-local.
 * No original PIN, biometric template, media bytes or recovery/master password is persisted.
 */
class AccessManager(
    context: Context,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val biometricAvailable: () -> Boolean = {
        BiometricManager.from(context.applicationContext)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    },
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val preferences = context.applicationContext.getSharedPreferences("arcanum_access", Context.MODE_PRIVATE)
    private val configuredMarker = File(context.applicationContext.filesDir, "arcanum-access.configured")
    private val monitor = Any()
    private var revision = 0L
    private var activePermit: ConfigurationPermit? = null
    private var activeBiometric: BiometricChallenge? = null
    private var persistenceFailed = false
    private val mutableState = MutableStateFlow(AccessState(readMode(), false, readPinLength()))
    val state: StateFlow<AccessState> = mutableState.asStateFlow()
    val isBiometricAvailable get() = biometricAvailable()

    private fun readMode(): ProtectionMode {
        val saved = runCatching { preferences.getString("mode", null) }.getOrElse { return ProtectionMode.PIN }
        if (saved == null) return if (configuredMarker.exists()) ProtectionMode.PIN else ProtectionMode.UNCONFIGURED
        return runCatching { ProtectionMode.valueOf(saved) }.getOrDefault(ProtectionMode.PIN)
            .let { if (it == ProtectionMode.UNCONFIGURED) ProtectionMode.PIN else it }
    }

    private fun readPinLength(): Int =
        runCatching { preferences.getInt("pin_digits", 6) }.getOrDefault(6).takeIf { it == 4 || it == 6 } ?: 6

    fun lock() = synchronized(monitor) {
        revision++
        activePermit = null
        activeBiometric = null
        mutableState.value = state.value.copy(unlocked = false)
    }

    fun requireUnlocked() {
        check(!persistenceFailed && state.value.unlocked) { "Сначала разблокируйте Arcanum" }
    }

    fun unlockWithoutProtection() = synchronized(monitor) {
        if (!persistenceFailed && state.value.mode == ProtectionMode.NONE) {
            mutableState.value = state.value.copy(unlocked = true)
        }
    }

    fun initialConfigurationPermit(): ConfigurationPermit = synchronized(monitor) {
        check(!persistenceFailed && state.value.mode == ProtectionMode.UNCONFIGURED) {
            "Защита уже настроена"
        }
        issuePermit()
    }

    fun unprotectedConfigurationPermit(): ConfigurationPermit = synchronized(monitor) {
        check(!persistenceFailed && state.value.mode == ProtectionMode.NONE && state.value.unlocked) {
            "Сначала подтвердите доступ"
        }
        issuePermit()
    }

    fun cancelConfiguration(permit: ConfigurationPermit) = synchronized(monitor) {
        if (activePermit == permit) activePermit = null
    }

    private fun issuePermit(): ConfigurationPermit {
        activeBiometric = null
        return ConfigurationPermit(UUID.randomUUID().toString(), revision, nowMillis()).also {
            activePermit = it
        }
    }

    private fun validPermit(permit: ConfigurationPermit): Boolean {
        val age = nowMillis() - permit.issuedAt
        return !persistenceFailed && activePermit == permit && permit.revision == revision &&
            age in 0..60_000L &&
            (state.value.mode == ProtectionMode.UNCONFIGURED || state.value.unlocked)
    }

    suspend fun configure(
        mode: ProtectionMode,
        permit: ConfigurationPermit,
        pin: String? = null,
        confirmation: String? = null
    ) = withContext(cryptoDispatcher) {
        require(mode != ProtectionMode.UNCONFIGURED)
        require(!mode.hasPin || (pin != null && validPin(pin) && pin == confirmation)) {
            "Введите и подтвердите PIN из 4 или 6 цифр"
        }
        require(!mode.hasBiometric || biometricAvailable()) { "Системная биометрия недоступна" }
        val startRevision = synchronized(monitor) {
            check(validPermit(permit)) { "Повторно подтвердите изменение защиты" }
            revision
        }
        // Cooperative boundary before expensive crypto; a lock/cancel must invalidate this operation.
        yield()
        val salt = if (mode.hasPin) ByteArray(32).also { SecureRandom().nextBytes(it) } else null
        val hash = salt?.let { derive(requireNotNull(pin), it) }
        currentCoroutineContext().ensureActive()
        synchronized(monitor) {
            check(revision == startRevision && validPermit(permit)) { "Доступ изменился; повторите подтверждение" }
            val editor = preferences.edit().clear().putString("mode", mode.name)
            if (salt != null && hash != null) {
                editor.putString("salt", Base64.getEncoder().encodeToString(salt))
                    .putString("hash", Base64.getEncoder().encodeToString(hash))
                    .putInt("pin_digits", requireNotNull(pin).length)
            }
            persist(editor)
            try { markConfigured() }
            catch (error: IOException) {
                failClosedOnPersistenceError()
                throw error
            }
            revision++
            activePermit = null
            activeBiometric = null
            mutableState.value = AccessState(mode, true, if (mode.hasPin) requireNotNull(pin).length else 6)
        }
    }

    suspend fun unlockWithPin(pin: String): Boolean {
        val proofRevision = verifyPin(pin, forConfiguration = false) ?: return false
        // Crypto and attempt persistence run off-thread. Publish on the caller's context
        // (main for the Activity), after rechecking any lock that happened during dispatch.
        currentCoroutineContext().ensureActive()
        return synchronized(monitor) {
            if (persistenceFailed || revision != proofRevision || !state.value.mode.hasPin) {
                false
            } else {
                mutableState.value = state.value.copy(unlocked = true)
                true
            }
        }
    }

    suspend fun authorizeConfigurationWithPin(pin: String): ConfigurationPermit? {
        val proofRevision = verifyPin(pin, forConfiguration = true) ?: return null
        return synchronized(monitor) {
            if (!persistenceFailed && revision == proofRevision && state.value.unlocked && state.value.mode.hasPin) {
                issuePermit()
            } else null
        }
    }

    private data class PinSnapshot(
        val revision: Long, val mode: ProtectionMode, val digits: Int, val salt: String?, val hash: String?
    )

    private suspend fun verifyPin(pin: String, forConfiguration: Boolean): Long? = withContext(cryptoDispatcher) {
        val snapshot = synchronized(monitor) {
            if (persistenceFailed || !state.value.mode.hasPin ||
                (forConfiguration && !state.value.unlocked)) return@withContext null
            if (forConfiguration) activePermit = null
            val now = nowMillis()
            if (preferences.getLong("blocked_until", 0L) > now) return@withContext null
            val failures = preferences.getInt("attempts", 0).coerceIn(0, 1000) + 1
            val delay = if (failures >= 5) (30_000L shl ((failures - 5) / 5).coerceAtMost(7)) else 0L
            val blockedUntil = if (now > Long.MAX_VALUE - delay) Long.MAX_VALUE else now + delay
            // Charge before deriving: killing the process cannot erase a completed guess.
            persist(preferences.edit().putInt("attempts", failures).putLong("blocked_until", blockedUntil))
            PinSnapshot(revision, state.value.mode, state.value.pinLength,
                preferences.getString("salt", null), preferences.getString("hash", null))
        }
        yield()
        val matches = runCatching {
            validPin(pin) && pin.length == snapshot.digits && snapshot.salt != null && snapshot.hash != null &&
                MessageDigest.isEqual(
                    derive(pin, Base64.getDecoder().decode(snapshot.salt)),
                    Base64.getDecoder().decode(snapshot.hash)
                )
        }.getOrDefault(false)
        currentCoroutineContext().ensureActive()
        synchronized(monitor) {
            if (!matches || persistenceFailed || revision != snapshot.revision ||
                state.value.mode != snapshot.mode || (forConfiguration && !state.value.unlocked)) {
                return@synchronized null
            }
            persist(preferences.edit().remove("attempts").remove("blocked_until"))
            revision
        }
    }

    fun remainingBlockMillis(): Long = synchronized(monitor) {
        (preferences.getLong("blocked_until", 0L) - nowMillis()).coerceAtLeast(0L)
    }

    fun beginBiometricAuthentication(forConfiguration: Boolean = false): BiometricChallenge? =
        synchronized(monitor) {
            if (persistenceFailed || !state.value.mode.hasBiometric || !biometricAvailable() ||
                (forConfiguration && !state.value.unlocked)) return@synchronized null
            activePermit = null
            BiometricChallenge(UUID.randomUUID().toString(), revision, forConfiguration).also {
                activeBiometric = it
            }
        }

    /** Invoke exclusively from BiometricPrompt.onAuthenticationSucceeded, never a UI button. */
    fun completeBiometricAuthentication(challenge: BiometricChallenge): BiometricResult =
        synchronized(monitor) {
            if (persistenceFailed || activeBiometric != challenge || challenge.revision != revision ||
                !state.value.mode.hasBiometric || !biometricAvailable() ||
                (challenge.forConfiguration && !state.value.unlocked)) {
                return@synchronized BiometricResult(false)
            }
            activeBiometric = null
            persist(preferences.edit().remove("attempts").remove("blocked_until"))
            if (challenge.forConfiguration) BiometricResult(true, issuePermit())
            else {
                mutableState.value = state.value.copy(unlocked = true)
                BiometricResult(true)
            }
        }

    fun cancelBiometricAuthentication(challenge: BiometricChallenge) = synchronized(monitor) {
        if (activeBiometric == challenge) activeBiometric = null
    }

    private fun validPin(pin: String): Boolean = (pin.length == 4 || pin.length == 6) && pin.all { it in '0'..'9' }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, 210_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword(); chars.fill('\u0000') }
    }

    private fun markConfigured() {
        if (!configuredMarker.exists()) {
            FileOutputStream(configuredMarker).use { output ->
                output.write(1)
                output.fd.sync()
            }
            FileChannel.open(configuredMarker.parentFile!!.toPath(), StandardOpenOption.READ).use { it.force(true) }
        }
    }

    private fun failClosedOnPersistenceError() {
        persistenceFailed = true
        revision++
        activePermit = null
        activeBiometric = null
        mutableState.value = state.value.copy(unlocked = false, persistenceError = true)
    }

    private fun persist(editor: SharedPreferences.Editor) {
        if (!editor.commit()) {
            failClosedOnPersistenceError()
            throw IOException("Не удалось надёжно сохранить настройки защиты")
        }
    }
}
