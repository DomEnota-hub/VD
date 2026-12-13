package com.domenota.arcanum

import android.app.Application
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.domenota.arcanum.security.AccessManager
import com.domenota.arcanum.security.BiometricChallenge
import com.domenota.arcanum.security.ConfigurationPermit
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStore
import com.domenota.arcanum.security.entryScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal enum class ChangeStage { CLOSED, VERIFY_CURRENT, SELECT_NEW }

/** Main-thread controller. AccessManager alone owns authorization and configuration permits. */
internal class SecurityViewModel internal constructor(
    application: Application,
    private val manager: AccessManager,
    private val store: SetupStore,
    private val optionsStore: SecurityOptionsStore,
    private val elapsedNow: () -> Long
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application,
        (application as ArcanumApplication).accessManager,
        application.setupStore, SecurityOptionsStore(application), SystemClock::elapsedRealtime)

    val access = manager.state
    val setup = store.step
    var foreground by mutableStateOf(false)
        private set
    var options by mutableStateOf(optionsStore.read())
        private set
    var changeStage by mutableStateOf(ChangeStage.CLOSED)
        private set
    private var changePermit: ConfigurationPermit? = null
    private var stoppedAt: Long? = null
    private var timeoutJob: Job? = null
    private var operation: Job? = null
    private var operationGeneration = 0L
    private var pending: Pending? = null
    private var autoAttemptToken: Long? = null
    private var permissionInFlight = false
    // Process-local, single-use handoff for a specific app-initiated Android result.
    private data class ImportDialog(val kind: String,val started: Long,var suspended:Boolean=false,var returned:Boolean=false)
    private var importDialog:ImportDialog?=null
    private var importDialogTimeout:Job?=null
    val hasImportDialog:Boolean get()=importDialog!=null
    @MainThread fun beginImportDialog(kind:String):Boolean {
        if(importDialog!=null || !foreground || busy || changeStage!=ChangeStage.CLOSED || route()!=EntryScreen.CATALOG)return false
        val request=ImportDialog(kind,elapsedNow())
        importDialog=request
        importDialogTimeout=viewModelScope.launch {
            delay(300_000L)
            if(importDialog===request)invalidateSession()
        }
        return true
    }
    private fun clearImportDialog(){
        importDialog=null;importDialogTimeout?.cancel();importDialogTimeout=null
    }
    @MainThread fun importDialogResult(kind:String){
        val request=importDialog ?: return
        if(request.kind!=kind)return
        if(!request.suspended)clearImportDialog() else request.returned=true
    }
    @MainThread fun cancelImportDialog(kind:String){
        if(importDialog?.kind==kind){
            if(importDialog?.suspended==true)invalidateSession() else clearImportDialog()
        }
    }
    // A user-leave hint may be followed by onStop. Only the matching result
    // permits resume; a second user-leave hint is an ordinary departure.
    @MainThread fun suspendForImportDialog(userLeave:Boolean):Boolean{
        val request=importDialog ?: return false
        if(request.returned || (userLeave && request.suspended) || !access.value.unlocked)return false
        val now=elapsedNow()
        if(now<request.started || now-request.started>=300_000L){invalidateSession();return false}
        request.suspended=true
        foreground=false
        return true
    }
    @MainThread fun finishImportDialogResume(){
        val request=importDialog ?: return
        val now=elapsedNow()
        val accepted=request.returned && now>=request.started && now-request.started<300_000L
        clearImportDialog()
        if(!accepted && request.suspended)invalidateSession()
    }

    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var resetToken by mutableLongStateOf(0L)
        private set
    var biometricAvailable by mutableStateOf(false)
        private set
    var promptCancelling by mutableStateOf(false)
        private set
    var unlockPromptWaiting by mutableStateOf(false)
        private set
    var reauthorizationPromptWaiting by mutableStateOf(false)
        private set

    // Secrets live only in process memory until submitted/cancelled, never SavedStateHandle.
    private sealed interface Pending {
        data class Initial(val mode: ProtectionMode, val pin: String?, val confirmation: String?) : Pending
        data class Unlock(val challenge: BiometricChallenge) : Pending
        data class Reauthorize(val challenge: BiometricChallenge) : Pending
        data class Change(val mode: ProtectionMode, val pin: String?, val confirmation: String?,
                          val permit: ConfigurationPermit) : Pending
        data object Cancelling : Pending
    }

    private fun route() = entryScreen(access.value, setup.value)
    private fun updateBusy() {
        // A cancelled prompt must never accept another prompt before its terminal callback.
        // But an absent callback must not indefinitely disable the independent PIN path.
        promptCancelling = pending == Pending.Cancelling
        unlockPromptWaiting = pending is Pending.Unlock
        reauthorizationPromptWaiting = pending is Pending.Reauthorize
        busy = operation != null || (pending != null && !promptCancelling) || permissionInFlight
    }
    private fun message(id: Int) = getApplication<Application>().getString(id)
    private fun fail() { error = message(R.string.security_operation_error) }

    @MainThread fun enterForeground(interactive: Boolean) {
        if (!interactive) return
        timeoutJob?.cancel()
        timeoutJob = null
        val previousStop = stoppedAt
        stoppedAt = null
        if (previousStop != null) options = optionsStore.read()
        if (previousStop != null && SecurityPolicy.shouldLock(options.lockDelayMillis, previousStop, elapsedNow())) {
            invalidateSession()
        }
        foreground = true
        biometricAvailable = runCatching { manager.isBiometricAvailable }.getOrDefault(false)
        if (!access.value.persistenceError && access.value.mode == ProtectionMode.NONE) {
            manager.unlockWithoutProtection()
        }
    }

    /** Ordinary backgrounding: revoke transient authentication immediately, then apply timer. */
    @MainThread fun leaveForeground(): Boolean {
        clearImportDialog()
        foreground = false
        if (stoppedAt != null) return promptCancelling
        val now = elapsedNow()
        stoppedAt = now
        val forceLock = options.lockDelayMillis == 0L || !access.value.unlocked ||
            operation != null || changeStage != ChangeStage.CLOSED || pending != null
        if (forceLock) return invalidateSession()
        resetToken++
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            while (!foreground && stoppedAt == now) {
                val left = SecurityPolicy.remaining(options.lockDelayMillis, now, elapsedNow())
                if (left == 0L) { invalidateSession(); break }
                delay(left)
            }
        }
        return false
    }

    @MainThread fun screenOff(): Boolean {
        foreground = false
        stoppedAt = elapsedNow()
        return invalidateSession()
    }

    /** Invalidate kernel challenges before requesting cancellation of the system prompt. */
    @MainThread fun invalidateSession(): Boolean {
        clearImportDialog()
        timeoutJob?.cancel()
        timeoutJob = null
        operationGeneration++
        manager.lock()
        operation?.cancel()
        operation = null
        changePermit = null
        changeStage = ChangeStage.CLOSED
        val hadPrompt = pending != null
        pending = if (hadPrompt) Pending.Cancelling else null
        resetToken++
        error = null
        updateBusy()
        return hadPrompt
    }

    @MainThread fun manualLock(): Boolean = if (access.value.mode.isProtected) invalidateSession() else false

    @MainThread private fun startOperation(block: suspend () -> Unit) {
        if (!foreground || busy) return
        error = null
        val generation = ++operationGeneration
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == operationGeneration) fail()
            } finally {
                if (generation == operationGeneration) {
                    operation = null
                    updateBusy()
                }
            }
        }
        operation = job
        updateBusy()
        job.start()
    }

    @MainThread fun acceptWelcome() {
        if (route() == EntryScreen.WELCOME) startOperation { store.acceptWelcome() }
    }

    private fun validTarget(mode: ProtectionMode, pin: String?, confirmation: String?): Boolean =
        mode != ProtectionMode.UNCONFIGURED && (!mode.hasPin ||
            (pin != null && pin.length in listOf(4, 6) && pin.all { it in '0'..'9' } && pin == confirmation))

    /** Returns true only if Activity should open the actual system biometric prompt. */
    @MainThread fun configure(mode: ProtectionMode, pin: String?, confirmation: String?): Boolean {
        if (!foreground || busy || route() != EntryScreen.PROTECTION) return false
        if (!validTarget(mode, pin, confirmation)) { fail(); return false }
        if (mode.hasBiometric) {
            if (!biometricAvailable || pending != null) { fail(); return false }
            error = null
            pending = Pending.Initial(mode, pin, confirmation)
            updateBusy()
            return true
        }
        configureInitial(mode, pin, confirmation)
        return false
    }

    private fun configureInitial(mode: ProtectionMode, pin: String?, confirmation: String?) {
        startOperation {
            val permit = manager.initialConfigurationPermit()
            try { manager.configure(mode, permit, pin, confirmation) }
            finally { manager.cancelConfiguration(permit) }
            if (foreground && access.value.unlocked) store.protectionConfigured(access.value)
        }
    }

    @MainThread fun unlockPin(pin: String) {
        if (route() != EntryScreen.UNLOCK || !access.value.mode.hasPin) return
        if (!validCurrentPin(pin)) return
        startOperation {
            if (!manager.unlockWithPin(pin)) error = message(R.string.security_wrong_pin)
        }
    }

    private fun validCurrentPin(pin: String) = pin.length == access.value.pinLength &&
        pin.all { it in '0'..'9' } && manager.remainingBlockMillis() == 0L

    @MainThread fun requestBiometric(automatic: Boolean = false): Boolean {
        if (!foreground || busy || pending != null || route() != EntryScreen.UNLOCK ||
            !access.value.mode.hasBiometric || !biometricAvailable) return false
        if (automatic && autoAttemptToken == resetToken) return false
        val challenge = manager.beginBiometricAuthentication() ?: return false
        autoAttemptToken = resetToken
        error = null
        pending = Pending.Unlock(challenge)
        updateBusy()
        return true
    }

    @MainThread fun cancelUnlockPrompt(): Boolean {
        val request = pending as? Pending.Unlock ?: return false
        if (!foreground || route() != EntryScreen.UNLOCK) return false
        manager.cancelBiometricAuthentication(request.challenge)
        // Keep the existing fence until the terminal system callback arrives.
        pending = Pending.Cancelling
        autoAttemptToken = resetToken
        updateBusy()
        return true
    }

    /** A confirmed import may outlive foreground access; issuing a new run may not. */
    @MainThread fun authorizeImport(batchId: String, permits: ImportRunPermits): String? {
        if (!foreground || busy || changeStage != ChangeStage.CLOSED || route() != EntryScreen.CATALOG) return null
        return permits.issue(batchId)
    }

    @MainThread fun beginChange() {
        if (!foreground || busy || route() != EntryScreen.CATALOG || changeStage != ChangeStage.CLOSED) return
        error = null
        changeStage = if (access.value.mode == ProtectionMode.NONE) ChangeStage.SELECT_NEW else ChangeStage.VERIFY_CURRENT
    }

    @MainThread fun authorizeChangePin(pin: String) {
        if (route() != EntryScreen.CATALOG || changeStage != ChangeStage.VERIFY_CURRENT ||
            !access.value.mode.hasPin || !validCurrentPin(pin)) return
        startOperation {
            val permit = manager.authorizeConfigurationWithPin(pin)
            if (permit == null) error = message(R.string.security_wrong_pin)
            else {
                changePermit = permit
                changeStage = ChangeStage.SELECT_NEW
            }
        }
    }

    @MainThread fun authorizeChangeBiometric(): Boolean {
        if (!foreground || busy || pending != null || route() != EntryScreen.CATALOG ||
            changeStage != ChangeStage.VERIFY_CURRENT || !biometricAvailable) return false
        val challenge = manager.beginBiometricAuthentication(forConfiguration = true) ?: return false
        error = null
        pending = Pending.Reauthorize(challenge)
        updateBusy()
        return true
    }

    @MainThread fun applyChange(mode: ProtectionMode, pin: String?, confirmation: String?): Boolean {
        if (!foreground || busy || route() != EntryScreen.CATALOG || changeStage != ChangeStage.SELECT_NEW) return false
        if (!validTarget(mode, pin, confirmation)) { fail(); return false }
        val permit = if (access.value.mode == ProtectionMode.NONE) manager.unprotectedConfigurationPermit()
            else changePermit ?: run { requireNewProof(); return false }
        changePermit = permit
        if (mode.hasBiometric) {
            if (!biometricAvailable || pending != null) { fail(); return false }
            error = null
            pending = Pending.Change(mode, pin, confirmation, permit)
            updateBusy()
            return true
        }
        configureChange(mode, pin, confirmation, permit)
        return false
    }

    private fun requireNewProof() {
        changePermit?.let(manager::cancelConfiguration)
        changePermit = null
        changeStage = if (access.value.mode == ProtectionMode.NONE) ChangeStage.SELECT_NEW else ChangeStage.VERIFY_CURRENT
        error = message(R.string.security_reauthorize)
    }

    private fun configureChange(mode: ProtectionMode, pin: String?, confirmation: String?, permit: ConfigurationPermit) {
        startOperation {
            try {
                manager.configure(mode, permit, pin, confirmation)
                changeStage = ChangeStage.CLOSED
                changePermit = null
                error = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                requireNewProof()
            } finally {
                manager.cancelConfiguration(permit)
            }
        }
    }

    /** Called by settings on dismiss; do not let an abandoned form retain a permit or a PIN. */
    @MainThread fun cancelReauthorizationPrompt():Boolean {
        val request=pending as? Pending.Reauthorize ?: return false
        if(changeStage!=ChangeStage.VERIFY_CURRENT)return false
        manager.cancelBiometricAuthentication(request.challenge)
        pending=Pending.Cancelling
        error=null
        updateBusy()
        return true
    }

    @MainThread fun cancelChange(): Boolean {
        if (changeStage == ChangeStage.CLOSED) return false
        operationGeneration++
        operation?.cancel()
        operation = null
        changePermit?.let(manager::cancelConfiguration)
        changePermit = null
        val request = pending
        if (request is Pending.Reauthorize) manager.cancelBiometricAuthentication(request.challenge)
        val hadPrompt = request is Pending.Reauthorize || request is Pending.Change || request == Pending.Cancelling
        if (hadPrompt) pending = Pending.Cancelling
        changeStage = ChangeStage.CLOSED
        error = null
        updateBusy()
        return hadPrompt
    }

    /** Call EXCLUSIVELY from BiometricPrompt.AuthenticationCallback.onAuthenticationSucceeded. */
    @MainThread fun biometricSucceeded() {
        val request = pending ?: return
        pending = null
        updateBusy()
        if (!foreground || request == Pending.Cancelling) return
        when (request) {
            is Pending.Initial -> if (route() == EntryScreen.PROTECTION) {
                configureInitial(request.mode, request.pin, request.confirmation)
            }
            is Pending.Unlock -> startOperation {
                val accepted = withContext(Dispatchers.IO) {
                    manager.completeBiometricAuthentication(request.challenge).accepted
                }
                if (!accepted) fail()
            }
            is Pending.Reauthorize -> startOperation {
                val result = withContext(Dispatchers.IO) {
                    manager.completeBiometricAuthentication(request.challenge)
                }
                val permit = result.configurationPermit
                if (!result.accepted || permit == null) fail()
                else {
                    changePermit = permit
                    changeStage = ChangeStage.SELECT_NEW
                }
            }
            is Pending.Change -> if (route() == EntryScreen.CATALOG && changeStage == ChangeStage.SELECT_NEW) {
                configureChange(request.mode, request.pin, request.confirmation, request.permit)
            }
            Pending.Cancelling -> Unit
        }
    }

    @MainThread fun biometricEnded(showError: Boolean) {
        val request = pending ?: return
        if (request is Pending.Unlock) manager.cancelBiometricAuthentication(request.challenge)
        if (request is Pending.Reauthorize) manager.cancelBiometricAuthentication(request.challenge)
        if (request is Pending.Change) requireNewProof()
        pending = null
        updateBusy()
        if (foreground && request != Pending.Cancelling && showError) {
            error = message(R.string.security_biometric_failed)
        }
    }

    @MainThread fun beginPermissions(): Boolean {
        if (!foreground || busy || route() != EntryScreen.PERMISSIONS) return false
        permissionInFlight = true
        error = null
        updateBusy()
        return true
    }

    @MainThread fun permissionsEnded(failed: Boolean = false) {
        if (!permissionInFlight) return
        permissionInFlight = false
        updateBusy()
        if (failed && foreground) fail()
        // A permission result is never an authentication result.
    }

    @MainThread fun finishPermissions() {
        if (route() == EntryScreen.PERMISSIONS) startOperation { store.finishPermissions(access.value) }
    }

    @MainThread fun updateOptions(next: SecurityOptions) {
        if (route() != EntryScreen.CATALOG || changeStage != ChangeStage.CLOSED) return
        startOperation {
            optionsStore.write(next)
            options = next
        }
    }

    fun remainingBlockMillis() = manager.remainingBlockMillis()

    override fun onCleared() {
        // A destroyed owner cannot keep an unlocked app session after its
        // viewModelScope timeout job has been cancelled. Rotation retains this VM.
        invalidateSession()
        super.onCleared()
    }
}
