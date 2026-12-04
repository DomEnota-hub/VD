package com.domenota.arcanum

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.entryScreen
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : FragmentActivity() {
    private lateinit var security: SecurityViewModel
    private lateinit var importInbox: ImportInbox
    private var importNotice by mutableStateOf<Int?>(null)
    private lateinit var prompt: BiometricPrompt
    private var receiverRegistered = false
    private var expectedPermissionDeparture = false
    // Only an actual screen-off/locked-display transition opens this recovery path.
    // Power broadcasts must not turn a background or manually locked Activity into a session.
    private var wakeReadinessPending = false
    private var departingForBackground = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        expectedPermissionDeparture = false
        security.permissionsEnded()
    }
    private val documentLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // Only store an opaque result; no source query, file read or enqueue before unlock.
        if (result.resultCode == Activity.RESULT_OK) {
            val payload = result.data
            if (payload == null || !importInbox.offerDocuments(payload)) {
                importNotice = R.string.import_inbox_busy
            }
        }
    }

    private val screenPowerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!::security.isInitialized) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> lockForScreenOff()
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> restoreWakeReadiness()
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag("ru"))
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        security = ViewModelProvider(this)[SecurityViewModel::class.java]
        importInbox = ViewModelProvider(this)[ImportInbox::class.java]
        // Recreate prompt callback after rotation, preserving the FragmentActivity prompt session.
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    security.biometricSucceeded()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    security.biometricEnded(showError = errorCode !in setOf(
                        BiometricPrompt.ERROR_CANCELED, BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON))
                }
                // A failed sensor scan is not a terminal result and never unlocks the session.
            })
        ContextCompat.registerReceiver(this, screenPowerReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        // Lifecycle ON_RESUME is dispatched after the Activity callback on modern Android.
        // Re-evaluate only a pending wake; normal owned-dialog behavior is unchanged.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                restoreWakeReadiness()
            }
        })
        val actions = SecurityActions(
            acceptWelcome = security::acceptWelcome,
            configure = { mode, pin, confirm -> if (security.configure(mode, pin, confirm)) showPrompt() },
            unlockPin = security::unlockPin,
            requestBiometric = { if (security.requestBiometric()) showPrompt() },
            requestPermissions = ::requestSetupPermissions,
            finishPermissions = security::finishPermissions
        )
        setContent {
            ArcanumTheme {
                val access by security.access.collectAsState()
                val setup by security.setup.collectAsState()
                val rootState = rememberSaveableStateHolder()
                val route = entryScreen(access, setup)
                val options = security.options
                val foreground = security.foreground
                SideEffect { applyPrivacy(options, foreground, route == EntryScreen.CATALOG) }
                var remaining by remember { mutableLongStateOf(0L) }
                LaunchedEffect(route, access.mode, security.resetToken, security.busy) {
                    if (route == EntryScreen.UNLOCK && access.mode.hasPin) {
                        while (true) {
                            remaining = security.remainingBlockMillis()
                            if (remaining == 0L) break
                            delay(minOf(1000L, remaining))
                        }
                    } else remaining = 0L
                }
                LaunchedEffect(route, access.mode, security.resetToken, foreground, security.biometricAvailable) {
                    if (route == EntryScreen.UNLOCK && foreground &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        security.requestBiometric(automatic = true)) showPrompt()
                }
                SecuritySurface(access, setup, security.biometricAvailable && !security.promptCancelling, security.busy,
                    remaining, security.resetToken, security.error, actions) {
                    // No eager database initialization or count query before the access gate.
                    rootState.SaveableStateProvider("catalog") {
                        val request = importInbox.authorizedRequest(::canUseImportUi)
                        if (request != null) {
                            val documents = remember(request.id) { DocumentSources(this@MainActivity, ::canUseImportUi) }
                            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                IncomingImportScreen(request, documents, ::canUseImportUi,
                                    onCancel = { importInbox.consume(request.id) },
                                    onConfirm = { sources, mode -> confirmDocumentImport(request, sources, mode) })
                            }
                        } else {
                            ArcanumRoot((application as ArcanumApplication).catalog,
                                securitySettings = {
                                    SecuritySettingsScreen(security, ::showPrompt, { prompt.cancelAuthentication() }, ::lockNow)
                                },
                                onLock = if (access.mode.isProtected) ::lockNow else null,
                                onImportFiles = if (canUseImportUi()) ::openDocuments else null,
                                importNotice = importNotice)
                        }
                    }
                }
            }
        }
    }

    private fun canUseImportUi(): Boolean =
        ::security.isInitialized && security.foreground && !security.busy &&
            security.changeStage == ChangeStage.CLOSED &&
            entryScreen(security.access.value, security.setup.value) == EntryScreen.CATALOG

    private fun openDocuments() {
        if (!canUseImportUi() || importInbox.hasPending) return
        importNotice = null
        // SAF is an external Activity: the ordinary background/lock policy stays intact.
        // On return the opaque result is shown only after a fresh authorized foreground.
        try { documentLauncher.launch(documentPickerIntent()) }
        catch (_: Exception) { importNotice = R.string.import_picker_failed }
    }

    private suspend fun confirmDocumentImport(request: IncomingImport, sources: List<ImportSource>,
                                               mode: com.domenota.arcanum.database.ImportMode) {
        if (importInbox.authorizedRequest(::canUseImportUi)?.id != request.id) throw ImportAccessDenied()
        val app = application as ArcanumApplication
        val batch = ImportSelectionQueue(app.catalog.importDao(), ::canUseImportUi)
            .enqueue(sources, mode, requestId = request.id)
        // No suspension between consuming the durable request and issuing the run.
        // On cancellation during the transaction the request can replay idempotently.
        if (!importInbox.consume(request.id)) return
        val permit = if (canUseImportUi()) security.authorizeImport(batch, app.importPermits) else null
        if (permit == null) {
            importNotice = R.string.import_queue_saved_not_started
            return
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, ImportService::class.java)
                .setAction(ImportService.ACTION_RUN)
                .putExtra(ImportService.EXTRA_BATCH, batch)
                .putExtra(ImportService.EXTRA_PERMIT, permit))
            // Delivery is not completion; the service may still reject or fail.
            importNotice = R.string.import_queue_saved
        } catch (_: Exception) {
            app.importPermits.revokeBatch(batch)
            app.importRuntime.report(batch, "FOREGROUND_START_DENIED")
            importNotice = R.string.import_queue_saved_not_started
        }
    }

    private fun isInteractive() = getSystemService(PowerManager::class.java).isInteractive
    private fun isDeviceLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun lockForScreenOff() {
        wakeReadinessPending = true
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (security.screenOff() && ::prompt.isInitialized) prompt.cancelAuthentication()
    }

    /**
     * Restore input readiness only. For protected modes, enterForeground never
     * authenticates a PIN or biometric challenge; screenOff already revoked them.
     * The OS broadcast is a hint, not proof: inspect the actual window and device.
     */
    private fun restoreWakeReadiness() {
        if (!::security.isInitialized || !wakeReadinessPending || departingForBackground ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
            !hasWindowFocus() || !isInteractive() || isDeviceLocked()) return
        security.enterForeground(true)
        wakeReadinessPending = false
    }

    private fun refreshForeground() {
        if (!isInteractive() || isDeviceLocked()) {
            if (!wakeReadinessPending) lockForScreenOff()
            return
        }
        if (wakeReadinessPending) restoreWakeReadiness()
        else security.enterForeground(true)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) restoreWakeReadiness()
    }

    override fun onStart() {
        super.onStart()
        refreshForeground()
    }

    override fun onResume() {
        super.onResume()
        departingForBackground = false
        expectedPermissionDeparture = false
        refreshForeground()
        if (security.requestBiometric(automatic = true)) showPrompt()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android also sets userLeaving for our own permission Activity.
        // Consume only its expected launch; a later HOME still follows the gate.
        if (expectedPermissionDeparture) {
            expectedPermissionDeparture = false
            return
        }
        // HOME can resume before Android delivers onStop.
        departingForBackground = true
        leaveForeground()
    }

    private fun leaveForeground() {
        if (!::security.isInitialized) return
        if (security.options.hideRecents || security.options.blockScreenshots) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (security.leaveForeground() && ::prompt.isInitialized) prompt.cancelAuthentication()
        applyPrivacy(security.options, false,
            entryScreen(security.access.value, security.setup.value) == EntryScreen.CATALOG)
    }

    override fun onStop() {
        departingForBackground = true
        expectedPermissionDeparture = false
        // Rotation retains the VM. A prior user-leave hint keeps the original
        // deadline: leaveForeground is idempotent until the next resume.
        if (!isChangingConfigurations) leaveForeground()
        super.onStop()
    }

    override fun onDestroy() {
        if (receiverRegistered) unregisterReceiver(screenPowerReceiver)
        super.onDestroy()
    }

    private fun lockNow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (security.manualLock()) prompt.cancelAuthentication()
    }

    private fun applyPrivacy(options: SecurityOptions, foreground: Boolean, authorized: Boolean) {
        if (SecurityPolicy.secureWindow(Build.VERSION.SDK_INT, options.blockScreenshots,
                options.hideRecents, foreground, authorized)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!options.hideRecents && authorized)
    }

    private fun showPrompt() {
        try {
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.security_prompt_title))
                .setSubtitle(getString(R.string.security_unlock_description))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText(getString(R.string.security_cancel))
                .build())
        } catch (_: Exception) {
            security.biometricEnded(showError = true)
        }
    }

    private fun requestSetupPermissions() {
        if (!security.beginPermissions()) return
        val requested = buildList {
            if (Build.VERSION.SDK_INT >= 33) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (requested.isEmpty()) {
            expectedPermissionDeparture = false
            security.permissionsEnded()
        } else {
            expectedPermissionDeparture = true
            try { permissionLauncher.launch(requested.toTypedArray()) }
            catch (_: Exception) {
                expectedPermissionDeparture = false
                security.permissionsEnded(failed = true)
            }
        }
    }
}
