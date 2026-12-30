package com.domenota.arcanum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable internal fun ErrorNotice(message:String,modifier:Modifier=Modifier,onDismiss:(()->Unit)?=null) {
    val error=MaterialTheme.colorScheme.error
    Surface(modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),color=lerp(MaterialTheme.colorScheme.surface,error,.10f),
        border=BorderStroke(1.dp,error.copy(alpha=.55f))) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.ErrorOutline,null,tint=error,modifier=Modifier.size(22.dp))
            Text(message,Modifier.weight(1f),color=error,style=MaterialTheme.typography.bodyMedium)
            if(onDismiss!=null)IconButton(onClick=onDismiss,modifier=Modifier.size(36.dp)){Icon(Icons.Outlined.Close,"Закрыть сообщение",tint=error)}
        }
    }
}
@Composable internal fun DiscardChangesDialog(onDiscard:()->Unit,onContinue:()->Unit) {
    Dialog(onDismissRequest=onContinue,properties=DialogProperties(securePolicy=SecureFlagPolicy.Inherit)) {
        Surface(shape=RoundedCornerShape(20.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),
            color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    Icon(Icons.Outlined.Edit,null,tint=MaterialTheme.colorScheme.primary)
                    Text("Отменить изменения?",style=MaterialTheme.typography.titleLarge)
                }
                Text("Несохранённые изменения будут потеряны.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    TextButton(onClick=onDiscard,modifier=Modifier.weight(1f),colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.error)){Text("Не сохранять")}
                    PrimaryAction(onClick=onContinue,modifier=Modifier.weight(1f)){Text("Продолжить")}
                }
            }
        }
    }
}

/** App-owned dialog presentation; callers retain the original authorization and busy gates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ArcanumAlertDialog(onDismissRequest:()->Unit,confirmButton:@Composable ()->Unit,
    modifier:Modifier=Modifier,dismissButton:(@Composable ()->Unit)?=null,title:(@Composable ()->Unit)?=null,
    text:(@Composable ()->Unit)?=null,destructive:Boolean=false) {
    Dialog(onDismissRequest=onDismissRequest,properties=DialogProperties(securePolicy=SecureFlagPolicy.Inherit)) {
        BoxWithConstraints(Modifier.fillMaxWidth().imePadding().padding(vertical=8.dp)) {
            Surface(modifier.fillMaxWidth().heightIn(max=maxHeight),shape=RoundedCornerShape(20.dp),
                color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
                DialogViewport(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp,
                        vertical = if (maxHeight < 200.dp) 4.dp else 18.dp),
                    header = {
                        if (title != null) Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val accent = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            Icon(if (destructive) Icons.Outlined.DeleteOutline else Icons.Outlined.Info,
                                null, tint = accent, modifier = Modifier.size(26.dp))
                            Box(Modifier.weight(1f)) {
                                ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                            }
                        }
                    },
                    body = {
                        if (text != null) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() }
                        }
                    },
                    footer = {
                        Column {
                            HorizontalDivider()
                            DialogActions {
                                dismissButton?.invoke()
                                confirmButton()
                            }
                        }
                    },
                )
            }
        }
    }
}
