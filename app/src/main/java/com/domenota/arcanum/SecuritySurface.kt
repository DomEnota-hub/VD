package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.security.AccessState
import com.domenota.arcanum.security.EntryScreen
import com.domenota.arcanum.security.ProtectionMode
import com.domenota.arcanum.security.SetupStep
import com.domenota.arcanum.security.entryScreen

/**
 * UI requests only. The integration controller must execute these against AccessManager,
 * serialize operations and supply fresh state. No callback in this surface grants access.
 */
internal class SecurityActions(
    val acceptWelcome: () -> Unit,
    val configure: (ProtectionMode, String?, String?) -> Unit,
    val unlockPin: (String) -> Unit,
    val requestBiometric: () -> Unit,
    val requestPermissions: () -> Unit,
    val finishPermissions: () -> Unit,
    val cancelUnlockPrompt: () -> Unit = {}
)

internal object SecurityTags {
    const val SAVE = "security_save"
    const val PIN = "security_pin"
    const val CONFIRM_PIN = "security_confirm_pin"
    const val FINISH = "security_finish"
    fun mode(mode: ProtectionMode) = "security_mode_${mode.name}"
}

/**
 * The catalog slot is not composed on any locked, unconfigured or failed route.
 * resetToken is advanced by the lifecycle controller on lock/stop to discard
 * transient PIN input even if the entry route itself has not changed.
 * No secret input is rememberSaveable or stored in a navigation argument.
 */
@Composable
internal fun SecuritySurface(
    access: AccessState,
    setup: SetupStep,
    biometricAvailable: Boolean,
    busy: Boolean,
    remainingBlockMillis: Long,
    resetToken: Long,
    error: String?,
    actions: SecurityActions,
    unlockPromptWaiting: Boolean = false,
    catalog: @Composable () -> Unit
) {
    val screen = entryScreen(access, setup)
    key(screen, resetToken) {
        when (screen) {
            EntryScreen.CATALOG -> catalog()
            EntryScreen.WELCOME -> SecurityFrame(R.string.security_welcome_title,
                R.string.security_step_welcome, busy, error) {
                Card {
                    Text(stringResource(R.string.security_data_warning),
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurface)
                }
                Button(onClick = actions.acceptWelcome, enabled = !busy,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.security_continue))
                }
            }
            EntryScreen.PROTECTION -> SecurityFrame(R.string.security_choose_title,
                R.string.security_step_protection, busy, error) {
                ProtectionForm(biometricAvailable, busy, onConfigure = actions.configure)
            }
            EntryScreen.UNLOCK -> AuthenticationScreen(
                access,biometricAvailable,busy,remainingBlockMillis,error,unlockPromptWaiting,
                stringResource(R.string.security_locked),SecurityTags.PIN,
                actions.unlockPin,actions.requestBiometric,actions.cancelUnlockPrompt)
            EntryScreen.PERMISSIONS -> SecurityFrame(R.string.security_permissions_title,
                R.string.security_step_permissions, busy, error) {
                Text(stringResource(R.string.security_permissions_media))
                Text(stringResource(R.string.security_permissions_notifications))
                OutlinedButton(onClick = actions.requestPermissions, enabled = !busy,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.security_request_permissions))
                }
                Button(onClick = actions.finishPermissions, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag(SecurityTags.FINISH)) {
                    Text(stringResource(R.string.security_finish_setup))
                }
            }
            EntryScreen.STORAGE_ERROR -> SecurityFrame(R.string.security_storage_error, null, false, null) {
                Text(stringResource(R.string.security_storage_error_description))
            }
        }
    }
}

@Composable
private fun SecurityFrame(
    title: Int,
    step: Int?,
    busy: Boolean,
    error: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeDrawingPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (step != null) Text(stringResource(step),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            Icon(Icons.Outlined.Lock, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            content()
            if (busy) {
                Text(stringResource(R.string.security_processing),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (error != null) ErrorNotice(error)
        }
    }
}

@Composable
internal fun ProtectionForm(
    biometricAvailable: Boolean,
    busy: Boolean,
    onCancel: (() -> Unit)? = null,
    error: String? = null,
    onConfigure: (ProtectionMode, String?, String?) -> Unit
) {
    var selected by remember { mutableStateOf<ProtectionMode?>(null) }
    var digits by remember { mutableIntStateOf(6) }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }

    val fields: @Composable () -> Unit = {
        ProtectionMode.entries.filter { it != ProtectionMode.UNCONFIGURED }.forEach { mode ->
            val enabled = !busy && (!mode.hasBiometric || biometricAvailable)
            val (title, description) = when (mode) {
                ProtectionMode.NONE -> R.string.security_none to R.string.security_none_description
                ProtectionMode.PIN -> R.string.security_pin to R.string.security_pin_description
                ProtectionMode.BIOMETRIC -> R.string.security_biometric to R.string.security_biometric_description
                ProtectionMode.BIOMETRIC_PIN -> R.string.security_both to R.string.security_both_description
                ProtectionMode.UNCONFIGURED -> error("Not a selectable protection mode")
            }
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().selectable(
                        selected = selected == mode, enabled = enabled, role = Role.RadioButton,
                        onClick = {
                            if (selected != mode) {
                                pin = ""
                                confirmation = ""
                                selected = mode
                            }
                        }
                    ).testTag(SecurityTags.mode(mode)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RadioButton(selected = selected == mode, onClick = null, enabled = enabled)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(title))
                    }
                }
            }
        }
        if (!biometricAvailable) Text(stringResource(R.string.security_biometric_unavailable),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)

        if (selected?.hasPin == true) {
            Text(stringResource(R.string.security_pin_length))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(4, 6).forEach { length ->
                    FilterChip(selected = digits == length, enabled = !busy,
                        onClick = {
                            if (digits != length) {
                                digits = length
                                pin = ""
                                confirmation = ""
                            }
                        },
                        label = { Text(stringResource(if (length == 4) R.string.security_pin_four
                            else R.string.security_pin_six)) })
                }
            }
            PinField(pin, digits, !busy, R.string.security_new_pin, SecurityTags.PIN) {
                pin = it
            }
            PinField(confirmation, digits, !busy, R.string.security_confirm_pin,
                SecurityTags.CONFIRM_PIN) { confirmation = it }
            if (confirmation.length == digits && pin != confirmation) {
                ErrorNotice(stringResource(R.string.security_pin_mismatch))
            }
        }
        if (error != null) ErrorNotice(error)
    }
    val mode = selected
    val valid = mode != null && (!mode.hasBiometric || biometricAvailable) &&
        (!mode.hasPin || (pin.length == digits && pin == confirmation))
    val save: @Composable (Modifier) -> Unit = { actionModifier ->
        PrimaryAction(
            enabled = valid && !busy,
            modifier = actionModifier.testTag(SecurityTags.SAVE),
            onClick = {
                val choice = selected ?: return@PrimaryAction
                if (busy || (choice.hasBiometric && !biometricAvailable) ||
                    (choice.hasPin && (pin.length != digits || pin != confirmation))) return@PrimaryAction
                val submitted = if (choice.hasPin) pin else null
                val repeated = if (choice.hasPin) confirmation else null
                pin = ""
                confirmation = ""
                onConfigure(choice, submitted, repeated)
            }
        ) { Text(stringResource(R.string.security_save_protection)) }
    }
    if (onCancel == null) {
        fields()
        save(Modifier.fillMaxWidth())
    } else {
        DialogViewport(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp),
            fillBody = true,
            header = { Text(stringResource(R.string.security_new_mode), style = MaterialTheme.typography.titleLarge) },
            body = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) { fields() }
            },
            footer = {
                DialogActions {
                    SecondaryAction(onClick = onCancel) { Text(stringResource(R.string.security_cancel)) }
                    save(Modifier)
                }
            },
        )
    }

}

/** Shared presentation only. The caller owns a purpose-specific authentication gate. */
@Composable
internal fun AuthenticationScreen(
    access:AccessState,biometricAvailable:Boolean,busy:Boolean,remainingBlockMillis:Long,
    error:String?,promptWaiting:Boolean,subtitle:String,pinTag:String,
    onPin:(String)->Unit,onBiometric:()->Unit,onCancelPrompt:()->Unit,
    onClose:(()->Unit)?=null
) {
    Surface(Modifier.fillMaxSize().testTag("authentication_surface"),color=MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            val short = maxHeight < 480.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = if (short) 8.dp else 20.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Image(painterResource(R.drawable.arcanum_logo),null,Modifier.size(if (short) 46.dp else 72.dp))
                Spacer(Modifier.height(if (short) 4.dp else 12.dp))
                Text(stringResource(R.string.app_name),style=MaterialTheme.typography.headlineSmall)
                Text(subtitle,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                val haptic=LocalHapticFeedback.current
                LaunchedEffect(error){if(error!=null && access.mode.hasPin)haptic.performHapticFeedback(HapticFeedbackType.LongPress)}
                Spacer(Modifier.height(if (short) 8.dp else 20.dp))
                UnlockForm(access,biometricAvailable,busy,remainingBlockMillis,onPin,onBiometric,onCancelPrompt,promptWaiting,pinTag)
                // Reserved error area: no shifting keypad when a PIN fails or work starts.
                Box(Modifier.fillMaxWidth().heightIn(min=36.dp).padding(top=8.dp),contentAlignment=Alignment.Center) {
                    if(error!=null)ErrorNotice(error)
                    else if(busy && !promptWaiting)Text(stringResource(R.string.security_processing),
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onClose!=null) TextButton(onClick=onClose) { Text(stringResource(R.string.security_cancel)) }
                else if (!short && access.mode == ProtectionMode.BIOMETRIC && !promptWaiting)
                    Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun UnlockForm(
    access: AccessState,
    biometricAvailable: Boolean,
    busy: Boolean,
    remainingBlockMillis: Long,
    onPin:(String)->Unit,onBiometric:()->Unit,onCancelPrompt:()->Unit,
    unlockPromptWaiting: Boolean,pinTag:String
) {
    if (unlockPromptWaiting) {
        Text(stringResource(R.string.security_waiting_biometric), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onCancelPrompt, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (access.mode.hasPin) R.string.security_use_pin_instead else R.string.security_cancel))
        }
    }
    if (access.mode == ProtectionMode.NONE) {
        // Only the controller may call unlockWithoutProtection for an explicitly saved NONE mode.
        return
    }
    var pin by remember { mutableStateOf("") }
    val blocked = remainingBlockMillis > 0L
    if (access.mode.hasPin) {
        UnlockPinPad(pin, access.pinLength, !busy && !blocked,pinTag) { value ->
            if (!busy && !blocked) {
                if (value.length == access.pinLength) {
                    pin = ""
                    onPin(value)
                } else pin = value
            }
        }
        if (blocked) {
            val seconds = ((remainingBlockMillis / 1000) +
                if (remainingBlockMillis % 1000 == 0L) 0 else 1)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            ErrorNotice(pluralStringResource(R.plurals.security_pin_blocked, seconds, seconds))
        }
    }
    if (access.mode.hasBiometric && !unlockPromptWaiting) {
        Box(Modifier.fillMaxWidth().padding(top=16.dp),contentAlignment=Alignment.Center) {
            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick={pin="";onBiometric()},enabled=biometricAvailable && !busy,
                    modifier=Modifier.size(if(access.mode.hasPin)56.dp else 92.dp)) {
                    Icon(Icons.Outlined.Fingerprint,stringResource(R.string.security_use_biometric),Modifier.size(if(access.mode.hasPin)28.dp else 46.dp))
                }
                if(!access.mode.hasPin)Text(stringResource(R.string.security_use_biometric),style=MaterialTheme.typography.bodyMedium)
            }
        }
        if (!biometricAvailable) ErrorNotice(stringResource(R.string.security_biometric_unavailable))
    }
}

@Composable
internal fun PinField(
    value: String,
    digits: Int,
    enabled: Boolean,
    label: Int,
    tag: String,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            if (enabled && next.length <= digits && next.all { it in '0'..'9' }) onChange(next)
        },
        label = { Text(stringResource(label)) },
        modifier = Modifier.fillMaxWidth().testTag(tag),
        enabled = enabled,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done, autoCorrectEnabled = false)
    )
}


/** Masked input retains editable accessibility semantics and the existing PIN tag.
 * Digits are never saveable. Both keyboard and pad feed the same authorization callback. */
@Composable
private fun UnlockPinPad(value: String,digits: Int,enabled: Boolean,tag:String,onChange: (String)->Unit) {
    BasicTextField(value=value,onValueChange={next->
        if(enabled && next.length<=digits && next.all {it in '0'..'9'})onChange(next)
    },enabled=enabled,singleLine=true,visualTransformation=PasswordVisualTransformation(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword,imeAction=ImeAction.Done,autoCorrectEnabled=false),
        modifier=Modifier.fillMaxWidth().testTag(tag),
        decorationBox={inner->
            Box(Modifier.fillMaxWidth().height(48.dp),contentAlignment=Alignment.Center) {
                Box(Modifier.alpha(0f)){inner()}
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    repeat(digits){index->
                        val dot by animateColorAsState(if(index<value.length)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            label="pinDot")
                        Surface(Modifier.size(12.dp),shape=CircleShape,color=dot){}
                    }
                }
            }
        })
    Spacer(Modifier.height(20.dp))
    Column(Modifier.widthIn(max=300.dp).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf("","0","←")).forEach { row->
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                row.forEach { key->
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                        if(key.isNotEmpty()) FilledTonalButton(
                            onClick={if(enabled){if(key=="←")onChange(value.dropLast(1)) else if(value.length<digits)onChange(value+key)}},
                            enabled=enabled,shape=CircleShape,modifier=Modifier.size(68.dp),contentPadding=PaddingValues(0.dp)) {
                            if(key=="←")Icon(Icons.Outlined.Backspace,"Удалить цифру")
                            else Text(key,style=MaterialTheme.typography.headlineSmall)
                        } else Spacer(Modifier.size(68.dp))
                    }
                }
            }
        }
    }
}
