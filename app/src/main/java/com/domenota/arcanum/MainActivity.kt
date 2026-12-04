package com.domenota.arcanum

import android.Manifest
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import com.domenota.arcanum.designsystem.ArcanumTheme
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.entryScreen
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : FragmentActivity() {
    private lateinit var security: SecurityViewModel
    private lateinit var prompt: BiometricPrompt
    private var receiverRegistered = false
    private var expectedPermissionDeparture = false

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        expectedPermissionDeparture = false
        security.permissionsEnded()
    }
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && ::security.isInitialized) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (security.screenOff()) prompt.cancelAuthentication()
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
        ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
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
                        ArcanumRoot((application as ArcanumApplication).catalog,
                            securitySettings = {
                                SecuritySettingsScreen(security, ::showPrompt, { prompt.cancelAuthentication() }, ::lockNow)
                            },
                            onLock = if (access.mode.isProtected) ::lockNow else null)
                    }
                }
            }
        }
    }

    private fun isInteractive() = getSystemService(PowerManager::class.java).isInteractive

    private fun refreshForeground() {
        if (isInteractive()) security.enterForeground(true)
        else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (security.screenOff()) prompt.cancelAuthentication()
        }
    }

    override fun onStart() {
        super.onStart()
        refreshForeground()
    }

    override fun onResume() {
        super.onResume()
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
        expectedPermissionDeparture = false
        // Rotation retains the VM. A prior user-leave hint keeps the original
        // deadline: leaveForeground is idempotent until the next resume.
        if (!isChangingConfigurations) leaveForeground()
        super.onStop()
    }

    override fun onDestroy() {
        if (receiverRegistered) unregisterReceiver(screenOffReceiver)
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
