package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextAlign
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
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Shield,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.security_current_mode), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(modeTitle), modifier=Modifier.fillMaxWidth(), textAlign=TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = security::beginChange, enabled = enabled,
                    border=BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=if(enabled) .65f else .25f)),
                    shape=MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.size(24.dp)) { Icon(Icons.Outlined.Shield,null,Modifier.size(22.dp)); Surface(Modifier.align(Alignment.BottomEnd).size(12.dp),shape=androidx.compose.foundation.shape.CircleShape,color=MaterialTheme.colorScheme.surface) { Icon(Icons.Outlined.Settings,null,Modifier.fillMaxSize()) } };Spacer(Modifier.width(8.dp));Text(stringResource(R.string.security_change_mode))
                    }
                if (access.mode.isProtected) Button(onClick = lock, enabled = enabled,
                    modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Lock,null);Spacer(Modifier.width(8.dp));Text(stringResource(R.string.security_lock_now))
                    }
            }
        }
        val timeoutLabels = listOf(R.string.security_timeout_now, R.string.security_timeout_15,
            R.string.security_timeout_30, R.string.security_timeout_60,
            R.string.security_timeout_300, R.string.security_timeout_900)
        val timeouts=SecurityPolicy.timeouts.mapIndexed {index,timeout->timeout.toString() to stringResource(timeoutLabels[index])}
        SettingsChoiceRow(stringResource(R.string.security_auto_lock),options.lockDelayMillis.toString(),timeouts,
            enabled && access.mode.isProtected) {
            val timeout=SecurityPolicy.timeouts.firstOrNull{value->value.toString()==it}
            if(timeout!=null)security.updateOptions(options.copy(lockDelayMillis=timeout))
        }
        Text(stringResource(R.string.security_privacy), style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OptionSwitch(R.string.security_block_screenshots, options.blockScreenshots, enabled) {
                    security.updateOptions(options.copy(blockScreenshots = it))
                }
                Text("Экраны авторизации всегда защищены от снимков.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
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
            ErrorNotice(it)
        }
        Spacer(Modifier.height(16.dp))
    }
    if (security.changeStage != ChangeStage.CLOSED) {
        val dismiss = { if (security.cancelChange()) cancelPrompt() }
        Dialog(onDismissRequest = dismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn)) {
            key(security.changeStage,security.resetToken) {
                when(security.changeStage) {
                    ChangeStage.VERIFY_CURRENT -> AuthenticationScreen(
                        access,security.biometricAvailable && !security.promptCancelling,
                        security.busy,remaining,security.error,security.reauthorizationPromptWaiting,
                        stringResource(R.string.security_verify_current),"security_current_pin",
                        security::authorizeChangePin,{if(security.authorizeChangeBiometric())showPrompt()},
                        {if(security.cancelReauthorizationPrompt())cancelPrompt()},onClose=dismiss)
                    ChangeStage.SELECT_NEW -> Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.security_new_mode),style=MaterialTheme.typography.titleLarge)
                            ProtectionForm(security.biometricAvailable && !security.promptCancelling,security.busy){mode,pin,confirm->
                                if(security.applyChange(mode,pin,confirm))showPrompt()
                            }
                            security.error?.let{ErrorNotice(it)}
                            OutlinedButton(onClick=dismiss,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.security_cancel))}
                        }
                    }
                    ChangeStage.CLOSED -> Unit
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
        ArcanumSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = accessibleLabel })
    }
}
