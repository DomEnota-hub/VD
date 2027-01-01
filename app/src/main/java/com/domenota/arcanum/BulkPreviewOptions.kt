package com.domenota.arcanum

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.domenota.arcanum.database.CatalogDatabase
import kotlinx.coroutines.CancellationException

@Composable
internal fun BulkPreviewOptions(catalog: CatalogDatabase, authorized: () -> Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext as ArcanumApplication
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val runtime = app.bulkPreviewRuntime
    val state by runtime.state.collectAsState()
    var summary by remember { mutableStateOf<BulkPreviewProgress?>(null) }
    var bytes by remember { mutableStateOf(0L) }
    var readError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val busy = state.starting || state.running
    val progress = if (busy) state.progress else summary ?: state.progress
    val status = state.message ?: readError
    fun access() = authorized() && enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(catalog, busy) {
        if (!busy) {
            try {
                summary = previewProgress(app, catalog, authorized)
                bytes = VideoPreviewStore.preparedBytes(app, authorized)
                readError = null
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                readError = "Не удалось проверить видеопревью"
            }
        }
    }
    Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,
        border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Outlined.VideoLibrary,null,tint=MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)){
                    Text("Видеопревью",style=MaterialTheme.typography.titleSmall)
                    Text(progress?.let{"Подготовлено ${it.ready} из ${it.total}"} ?: "Проверка…",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            progress?.let{p->if(p.total>0)LinearProgressIndicator(progress={p.ready.toFloat()/p.total},modifier=Modifier.fillMaxWidth())}
            if(bytes>0)Text("Занято: "+Formatter.formatFileSize(context,bytes),style=MaterialTheme.typography.bodySmall)
            status?.let{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(busy)OutlinedButton(onClick={BulkPreviewService.pause(context)},enabled=state.running && authorized(),modifier=Modifier.fillMaxWidth()){Text("Пауза")}
            else OutlinedButton(onClick={confirm=true},enabled=enabled && authorized() && progress?.let{it.ready<it.total}==true,
                modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=.65f)),shape=RoundedCornerShape(12.dp)){
                Text(if(progress?.ready==0)"Подготовить все видеопревью" else "Продолжить подготовку")
            }
        }
    }
    if(confirm)ArcanumAlertDialog(onDismissRequest={confirm=false},title={Text("Подготовить видеопревью?")},
        text={Text("Фрагменты будут сохранены в приватном хранилище. Дополнительное место: не более "+Formatter.formatFileSize(context,MAX_PREVIEW_BYTES*((progress?.total ?: 0)-(progress?.ready ?: 0)).coerceAtLeast(0))+". Можно остановить и продолжить позже.")},
        confirmButton={PrimaryAction(onClick={confirm=false;BulkPreviewService.start(context,runtime,::access)}){Text("Подготовить")}},dismissButton={SecondaryAction(onClick={confirm=false}){Text("Отмена")}})
}
