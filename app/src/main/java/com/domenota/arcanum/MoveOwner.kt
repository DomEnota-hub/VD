package com.domenota.arcanum

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import com.domenota.arcanum.database.ImportItemEntity

internal enum class ContinueImportSource { FILES, GALLERY }

/** Foreground SAF decisions and import-queue navigation. */
internal class MoveOwner: ViewModel() {
    var target by mutableStateOf<ImportItemEntity?>(null)
    var autoBatch: String? by mutableStateOf(null)
    // Opaque navigation state, process memory only; never restores a deletion permit.
    var queueOpen by mutableStateOf(false)
    var queueBatch by mutableStateOf<String?>(null)
    var pendingNoticeBatch by mutableStateOf<String?>(null)
    // Only opaque batch IDs and picker types, retained across Activity recreation.
    private val importSources = linkedMapOf<String, ContinueImportSource>()
    fun rememberImportSource(batch: String, source: ContinueImportSource?) {
        if (source == null) importSources.remove(batch) else importSources[batch] = source
    }
    fun continueImportSource(batch: String?): ContinueImportSource? = importSources[batch]
    var writeResult: Intent? by mutableStateOf(null)
    var job: kotlinx.coroutines.Job? = null
    var busy by mutableStateOf(false)
    var progress by mutableStateOf<MoveProgress?>(null)
    var attemptedGalleryConsent: GalleryMove.Consent? = null
    var reconciled by mutableStateOf(false)
    var message: String? by mutableStateOf(null)
    var messageBatch:String? by mutableStateOf(null)
    fun cancelTarget() { if(!busy) {target=null;writeResult=null} }
}

@Composable
internal fun MoveConfirmation(owner: MoveOwner,onConfirm: () -> Unit,onGrantWrite: () -> Unit,showMessage:Boolean=true) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val notices=LocalArcanumNotices.current
    val row=owner.target
    if(row!=null && !owner.busy && owner.message==null) AlertDialog(onDismissRequest=owner::cancelTarget,
        title={Text("Завершить перенос?")},
        text={Column {
            Text(row.originalName)
            val uri=android.net.Uri.parse(row.sourceUri)
            if(uri.authority!="media" && !automaticMoveDocument(uri))Text("Удаление через сторонний источник может затронуть синхронизированную копию. Подтверждение относится только к этому файлу.",style=MaterialTheme.typography.bodySmall)
        }},
        confirmButton={TextButton(enabled=!owner.busy,onClick=onConfirm) {Text("Проверить и переместить")}},
        dismissButton={TextButton(enabled=!owner.busy,onClick=owner::cancelTarget) {Text("Оставить оригинал")}})
    if(showMessage && row==null)owner.message?.let { message ->
        LaunchedEffect(message) {
            notices?.show(message,message.startsWith("Не удалось") || message.contains("не поддерживает"))
            owner.message=null
        }
    }
    if(showMessage && row!=null)owner.message?.let { message -> AlertDialog(onDismissRequest={owner.message=null},
        title={Text("Перенос")},text={Text(message)},
        confirmButton={TextButton(onClick={owner.message=null}) {Text("Понятно")}},
        dismissButton={if(row!=null && !owner.busy &&
            supportedMoveDocument(context,android.net.Uri.parse(row.sourceUri))) TextButton(onClick={owner.message=null;onGrantWrite()}) {Text("Выбрать тот же файл с правом записи")}}) }
}
