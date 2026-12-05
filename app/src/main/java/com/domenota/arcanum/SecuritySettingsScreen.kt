package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.domenota.arcanum.security.ProtectionMode

@Composable
internal fun SecuritySettingsScreen(
    security: SecurityViewModel,
    showPrompt: () -> Unit,
    cancelPrompt: () -> Unit,
    lock: () -> Unit
) {
    val access by security.access.collectAsState()
    val options = security.options
    var remaining by remember { mutableLongStateOf(0L) }
    LaunchedEffect(security.changeStage, security.busy) {
        if (security.changeStage == ChangeStage.VERIFY_CURRENT && access.mode.hasPin) {
            while (true) {
                remaining = security.remainingBlockMillis()
                if (remaining == 0L) break
                kotlinx.coroutines.delay(minOf(1000L, remaining))
            }
        } else remaining = 0L
    }
    val enabled = !security.busy && security.changeStage == ChangeStage.CLOSED
    val modeTitle = when (access.mode) {
        ProtectionMode.NONE -> R.string.security_none
        ProtectionMode.PIN -> R.string.security_pin
        ProtectionMode.BIOMETRIC -> R.string.security_biometric
        ProtectionMode.BIOMETRIC_PIN -> R.string.security_both
        ProtectionMode.UNCONFIGURED -> R.string.security_choose_title
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.security_choose_title), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Shield,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.security_current_mode), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(modeTitle), style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = security::beginChange, enabled = enabled,
                    modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Edit,null);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.security_change_mode))
                    }
                if (access.mode.isProtected) Button(onClick = lock, enabled = enabled,
                    modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Lock,null);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.security_lock_now))
                    }
            }
        }
        Text(stringResource(R.string.security_auto_lock), style = MaterialTheme.typography.titleLarge)
        val timeoutLabels = listOf(R.string.security_timeout_now, R.string.security_timeout_15,
            R.string.security_timeout_30, R.string.security_timeout_60,
            R.string.security_timeout_300, R.string.security_timeout_900)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                SecurityPolicy.timeouts.forEachIndexed { index, timeout ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = options.lockDelayMillis == timeout,
                            enabled = enabled && access.mode.isProtected,
                            onClick = { security.updateOptions(options.copy(lockDelayMillis = timeout)) })
                        Text(stringResource(timeoutLabels[index]))
                    }
                }
                Text(stringResource(R.string.security_screen_off_immediate),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(stringResource(R.string.security_privacy), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionSwitch(R.string.security_block_screenshots, options.blockScreenshots, enabled) {
                    security.updateOptions(options.copy(blockScreenshots = it))
                }
                HorizontalDivider()
                OptionSwitch(R.string.security_hide_recents, options.hideRecents, enabled) {
                    security.updateOptions(options.copy(hideRecents = it))
                }
                if (Build.VERSION.SDK_INT < 33 && options.hideRecents) {
                    Text(stringResource(R.string.security_legacy_privacy),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (security.changeStage == ChangeStage.CLOSED) security.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
    }
    if (security.changeStage != ChangeStage.CLOSED) {
        val dismiss = { if (security.cancelChange()) cancelPrompt() }
        Dialog(onDismissRequest = dismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn)) {
            Surface(Modifier.fillMaxWidth(.94f).heightIn(max = 680.dp),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    key(security.changeStage, security.resetToken) {
                        when (security.changeStage) {
                            ChangeStage.VERIFY_CURRENT -> {
                                Text(stringResource(R.string.security_verify_current), style = MaterialTheme.typography.titleLarge)
                                var pin by remember { mutableStateOf("") }
                                if (access.mode.hasPin) {
                                    PinField(pin, access.pinLength, !security.busy && remaining == 0L,
                                        R.string.security_enter_pin, "security_current_pin") { value ->
                                        if (value.length == access.pinLength) {
                                            pin = ""
                                            security.authorizeChangePin(value)
                                        } else pin = value
                                    }
                                    if (remaining > 0) {
                                        val seconds = ((remaining / 1000) + if (remaining % 1000 == 0L) 0 else 1)
                                            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                        Text(pluralStringResource(R.plurals.security_pin_blocked, seconds, seconds),
                                            color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                if (access.mode.hasBiometric) {
                                    OutlinedButton(onClick = {
                                        pin = ""
                                        if (security.authorizeChangeBiometric()) showPrompt()
                                    }, enabled = security.biometricAvailable && !security.busy && !security.promptCancelling,
                                        modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.security_use_biometric))
                                    }
                                }
                            }
                            ChangeStage.SELECT_NEW -> {
                                Text(stringResource(R.string.security_new_mode), style = MaterialTheme.typography.titleLarge)
                                ProtectionForm(security.biometricAvailable && !security.promptCancelling, security.busy) { mode, pin, confirm ->
                                    if (security.applyChange(mode, pin, confirm)) showPrompt()
                                }
                            }
                            ChangeStage.CLOSED -> Unit
                        }
                    }
                    if (security.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    security.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.security_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionSwitch(label: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        val accessibleLabel = stringResource(label)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surface,
                uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.semantics { contentDescription = accessibleLabel })
    }
}
