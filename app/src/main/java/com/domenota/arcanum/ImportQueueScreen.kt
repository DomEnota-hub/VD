package com.domenota.arcanum

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.ImportDao
import com.domenota.arcanum.database.ImportBatchProgress
import com.domenota.arcanum.database.ImportBatchEntity
import com.domenota.arcanum.database.ImportItemEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Only mounted in the foreground authorized catalog route. Never save source metadata. */
@Composable
internal fun ImportCompactPanel(dao: ImportDao, runtime: ImportRuntime, onOpen: (String?) -> Unit) {
    val runs by runtime.runs.collectAsState()
    if (runs.isNotEmpty()) {
        Card(onClick = { onOpen(runs.firstOrNull()?.batchId) },shape=RoundedCornerShape(12.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.import_queue_title), style = MaterialTheme.typography.bodyMedium)
                val run = runs.firstOrNull()
                if (run != null) {
                    Text(stringResource(R.string.import_running))
                    CurrentImportProgress(run.progress)
                }
            }
        }
    }
}

@Composable
private fun ImportHistoryCard(batch:ImportBatchEntity,progress:ImportBatchProgress?,running:Boolean,onOpen:()->Unit) {
    val context=LocalContext.current
    Card(onClick=onOpen,modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.FileDownload,null,tint=MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(if(batch.mode=="MOVE")"Перемещение" else "Копирование",style=MaterialTheme.typography.titleSmall)
                Text(android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(batch.createdAt))+
                    " · "+android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(batch.createdAt)),style=MaterialTheme.typography.bodySmall)
                progress?.let { p ->
                    val work=p.queuedCount+p.copyingCount+p.verifiedCount+p.committedCount
                    val status=when {
                        running -> "В процессе"
                        work>0 -> "Ожидает продолжения"
                        p.duplicateCount>0 -> "Ожидает решения"
                        p.moveWaitingCount>0 -> "Перенос не завершён"
                        p.failedCount>0 -> "Завершено с ошибками"
                        else -> "Завершено"
                    }
                    Text("${p.totalCount} файлов · "+Formatter.formatFileSize(context,p.knownSourceBytes),style=MaterialTheme.typography.bodySmall)
                    Text(status,color=if(running || p.moveWaitingCount>0 || p.duplicateCount>0)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style=MaterialTheme.typography.labelMedium)
                }
            }
            Icon(Icons.Outlined.ChevronRight,null)
        }
    }
}

@Composable
internal fun CurrentImportProgress(progress: ImportProgress?) {
    val context = LocalContext.current
    if (progress != null) {
        val done = Formatter.formatFileSize(context, progress.copiedBytes)
        val total = progress.expectedBytes
        Text(if (total == null) stringResource(R.string.import_current_unknown, done)
            else stringResource(R.string.import_current_known, done, Formatter.formatFileSize(context, total)),
            style = MaterialTheme.typography.bodySmall)
        progress.bytesPerSecond?.let{Text(Formatter.formatFileSize(context,it)+"/с",style=MaterialTheme.typography.labelSmall)}
        if (total != null && total > 0) {
            val fraction = (progress.copiedBytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
            TransferProgressBar(fraction)
        }
    }
}

@Composable
internal fun ImportQueueScreen(
    dao: ImportDao, runtime: ImportRuntime, initialBatch: String?,
    isAuthorized: () -> Boolean, onClose: () -> Unit,
    onResume: suspend (String) -> Unit, onPause: suspend (String) -> Unit,
    onRetry: suspend (String, String) -> Unit,
    onKeepBoth: suspend (ImportItemEntity) -> Unit,
    onRegrant: (ImportItemEntity) -> Unit,
    onFinishMove: ((ImportItemEntity) -> Unit)? = null,
    onSkipMove: (suspend (ImportItemEntity) -> Unit)? = null,
    onSkipDuplicate: (suspend (ImportItemEntity)->Unit)?=null,
    onCancelQueued: (suspend (String)->Unit)?=null,
    automaticBatch:String?=null,
    onAutoFinish: ((ImportItemEntity)->Unit)?=null,
    moveBusy: Boolean=false,
    moveProgress: MoveProgress?=null,
    onRetryMove: ((String) -> Unit)?=null,
    onPauseMove: ((String) -> Unit)?=null,
    moveNotice:String?=null,moveNoticeBatch:String?=null,onDismissMoveNotice:()->Unit={},
    onRemainingDuplicates:(suspend (ImportItemEntity,ImportDuplicatePolicy)->Unit)?=null,
    onBatchSelected:((String?)->Unit)?=null,
    onContinueImport:(()->Unit)?=null
) {
    var selected by remember(initialBatch) { mutableStateOf(initialBatch) }
    fun select(value:String?) {selected=value;onBatchSelected?.invoke(value)}
    var batches by remember(dao) { mutableStateOf(emptyList<ImportBatchEntity>()) }
    var batchLimit by remember(dao) { mutableIntStateOf(30) }
    var batchSummaries by remember(dao) { mutableStateOf(emptyMap<String,ImportBatchProgress>()) }
    var duplicateDecision by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var applyAll by remember(selected,duplicateDecision) {mutableStateOf(false)}
    var duplicateSkip by remember(selected){mutableStateOf<ImportItemEntity?>(null)}
    var cancelRemainder by remember(selected){mutableStateOf(false)}
    var summary by remember(selected) { mutableStateOf<ImportBatchProgress?>(null) }
    var nextMove by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var retainable by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var skipDecision by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var page by remember(selected) { mutableStateOf(emptyList<ImportItemEntity>()) }
    var issues by remember(selected){mutableStateOf(emptyList<ImportItemEntity>())}
    var itemLimit by remember(selected) { mutableIntStateOf(50) }
    var showWaiting by remember(selected) { mutableStateOf(false) }
    var showFinished by remember(selected) { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val runs by runtime.runs.collectAsState()
    val serviceError by runtime.error.collectAsState()
    val execution by runtime.execution.collectAsState()
    val queryEpoch=remember(selected,revision,execution.generation,moveBusy){Any()}
    var summaryEpoch by remember(selected){mutableStateOf<Any?>(null)}
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun requireAccess() { if (!isAuthorized()) throw ImportAccessDenied() }
    fun action(block: suspend () -> Unit) {
        if (busy || !isAuthorized()) return
        busy = true
        scope.launch {
            try { requireAccess(); block(); revision++ }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    BackHandler { if (selected != null) select(null) else onClose() }
    LaunchedEffect(dao, batchLimit, revision, selected) {
        if(selected!=null)return@LaunchedEffect
        try {
            requireAccess()
            dao.observeHistoryBatches(batchLimit).collect { requireAccess(); batches = it }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { error = true }
    }
    LaunchedEffect(dao, batchLimit, revision, selected) {
        if(selected!=null)return@LaunchedEffect
        try {
            dao.observeRecentProgress(batchLimit).collect { values ->
                requireAccess();batchSummaries=values.associateBy { it.batchId }
            }
        }catch(c:CancellationException){throw c}
        catch(_:Exception){error=true}
    }
    LaunchedEffect(dao, selected, itemLimit, revision) {
        val batch=selected ?: return@LaunchedEffect
        try {
            dao.observeQueueItems(batch,itemLimit).collect { rows -> requireAccess();page=rows }
        }catch(c:CancellationException){throw c}
        catch(_:Exception){error=true}
    }
    LaunchedEffect(dao,selected,itemLimit,revision){
        val batch=selected ?: return@LaunchedEffect
        try{dao.observeQueueIssues(batch,itemLimit).collect{requireAccess();issues=it}}
        catch(c:CancellationException){throw c}catch(_:Exception){error=true}
    }
    LaunchedEffect(dao,queryEpoch) {
        val id = selected ?: return@LaunchedEffect
        val generation=execution.generation
        try {
            // Coalesce Room invalidations by polling bounded projections; progress
            // bytes are already throttled in the process-local service registry.
            while (true) {
                requireAccess()
                runtime.expireStarts()
                val value = dao.observeProgress(id).first()
                val pending = if (value?.mode == "MOVE" && onFinishMove != null) dao.nextMoveConfirmation(id) else null
                val keep = if (value?.mode == "MOVE" && onSkipMove != null) dao.nextMoveRetainable(id) else null
                requireAccess()
                if(runtime.execution.value.generation==generation){
                    summary = value
                    nextMove = pending
                    retainable = keep
                    summaryEpoch=queryEpoch
                }
                delay(1000)
            }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { error = true }
    }
    LaunchedEffect(automaticBatch,selected,summary,nextMove,runs) {
        val value=summary
        val candidate=nextMove
        if(automaticBatch!=null && automaticBatch==selected && candidate!=null && candidate.batchId==selected &&
            ((candidate.sourceUri.startsWith("content://media/") && android.os.Build.VERSION.SDK_INT>=30) ||
                (automaticMoveDocument(android.net.Uri.parse(candidate.sourceUri)) && AndroidMoveSources(context,com.domenota.arcanum.database.SourceRemovalRoute.DOCUMENT).hasDocumentWrite(candidate.sourceUri))) &&
            TransferAcceptance.EXTERNAL_SOURCE_REMOVAL && value!=null && value.runState=="READY" &&
            value.queuedCount+value.copyingCount+value.verifiedCount+value.committedCount==0 &&
            value.duplicateCount==0 && runs.none{it.batchId==selected} && isAuthorized())onAutoFinish?.invoke(candidate)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CatalogAction(Icons.Outlined.ArrowBack,stringResource(R.string.import_previous),modifier=Modifier.testTag("import_queue_back")){if(selected!=null)select(null) else onClose()}
            Text(if(selected==null)"Операции импорта" else "Импорт", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
        }
        if (error) {
            ErrorNotice(stringResource(R.string.import_read_error))
            CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry)){error=false;revision++}
        }
        val id = selected
        if(moveNotice!=null && moveNoticeBatch!=null && (id==null || id==moveNoticeBatch) &&
            !(id==moveNoticeBatch && summaryEpoch===queryEpoch && execution.idle(moveNoticeBatch) && !moveBusy &&
                summary?.let{it.totalCount>0 && it.completedCount==it.totalCount}==true))Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(moveNotice,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                CatalogAction(Icons.Outlined.Close,"Закрыть итог",onClick=onDismissMoveNotice)
            }
        }
        if (id == null) {
            fun unfinished(batch: ImportBatchEntity):Boolean {
                val p=batchSummaries[batch.id] ?: return true
                return runs.any{it.batchId==batch.id} || p.queuedCount+p.copyingCount+p.verifiedCount+
                    p.committedCount+p.duplicateCount+p.moveWaitingCount>0
            }
            val pending=batches.filter(::unfinished)
            val finished=batches.filterNot(::unfinished)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if(pending.isNotEmpty())item { Text("Активные · ${pending.size}",style=MaterialTheme.typography.titleSmall) }
                items(pending,key={it.id}) { batch ->
                    ImportHistoryCard(batch,batchSummaries[batch.id],runs.any{it.batchId==batch.id},onOpen={if(isAuthorized())select(batch.id)})
                }
                if(finished.isNotEmpty())item { Text("История",style=MaterialTheme.typography.titleSmall) }
                items(finished,key={it.id}) { batch ->
                    ImportHistoryCard(batch,batchSummaries[batch.id],false,onOpen={if(isAuthorized())select(batch.id)})
                }
                if(batches.size==batchLimit && batchLimit<Int.MAX_VALUE)item {
                    TextButton(onClick={batchLimit=(batchLimit.toLong()+30).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}){Text("Показать ещё")}
                }
            }
        } else {
            val active = runs.firstOrNull { it.batchId == id }
            val value = summary
            val settled=summaryEpoch===queryEpoch && execution.idle(id) && active==null && !moveBusy
            val starting=id in execution.starting
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if (value == null && (starting || active != null)) Text("Подготовка импорта")
            if (serviceError?.batchId == id) ErrorNotice(stringResource(R.string.import_service_error))
            if (value != null) {
                val handled = value.completedCount + value.retainedCount + value.failedCount + value.skippedCount
                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {

                        // Room's durable published count supersedes transient worker bytes.
                        val partial=active?.progress?.takeIf{value.copyingCount+value.verifiedCount>0}?.let { p -> when(p.phase) {
                            "COPYING","VERIFIED"->p.copiedBytes
                            "VERIFYING"->p.expectedBytes ?: 0L
                            else->0L
                        } } ?: 0L
                        val copied=if(value.publishedBytes>Long.MAX_VALUE-partial)Long.MAX_VALUE else value.publishedBytes+partial
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Text(if(value.mode=="MOVE")"Перемещение" else "Копирование",style=MaterialTheme.typography.labelMedium,modifier=Modifier.weight(1f))
                            Text(Formatter.formatFileSize(context,copied) + if(value.unknownSizeCount==0) " / "+Formatter.formatFileSize(context,value.knownSourceBytes) else "",
                                style=MaterialTheme.typography.bodySmall)
                        }
                        val total=value.knownSourceBytes
                        val completed=settled && value.totalCount>0 && value.completedCount==value.totalCount
                        val fraction=if(value.unknownSizeCount==0 && total>0)(copied.toDouble()/total.toDouble()).toFloat() else if(value.totalCount>0) handled.toFloat()/value.totalCount else null
                        TransferSummaryRing(fraction,completed,when {
                            completed && settled -> if(value.mode=="MOVE")"Перенос завершён" else "Импорт завершён"
                            moveBusy -> "Перемещение"
                            active!=null -> "Копирование"
                            starting -> "Подготовка импорта"
                            !settled -> "Обновление состояния"
                            value.moveWaitingCount>0 -> "Файлы сохранены. Подтвердите завершение переноса"
                            value.duplicateCount>0 -> "Ожидает решения"
                            handled==value.totalCount && value.totalCount>0 -> "Обработка завершена"
                            else -> "Ожидает продолжения"
                        },"$handled из ${value.totalCount} файлов")
                    }
                }
                val pendingRemoval=(value.moveWaitingCount-value.duplicateCount).coerceIn(0,value.retainedCount)
                ImportResultCounts(value.completedCount+value.retainedCount,value.skippedCount,value.failedCount,
                    retained=value.retainedCount-pendingRemoval,waiting=value.duplicateCount,pendingRemoval=pendingRemoval)
                active?.progress?.let { progress ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Outlined.InsertDriveFile,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    page.firstOrNull{it.id==progress.itemId}?.let { Text(it.originalName,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall) }
                                    Text(when(progress.phase) {"VERIFYING"->"Проверка SHA-256";"VERIFIED"->"Сохранение";else->"Копирование"},style=MaterialTheme.typography.bodySmall)
                                }
                                progress.expectedBytes?.takeIf{it>0L}?.let{total->Text("${(100*progress.copiedBytes.toDouble()/total).toInt().coerceIn(0,100)}%",color=MaterialTheme.colorScheme.primary)}
                            }
                            CurrentImportProgress(progress)
                        }
                    }
                }
                if (value.unknownSizeCount > 0) Text(stringResource(R.string.import_unknown_count, value.unknownSizeCount))
                if (value.runState == "PAUSED") Text(stringResource(R.string.import_paused))
                val work = value.queuedCount + value.copyingCount + value.verifiedCount + value.committedCount
                
                if(moveBusy) {
                    val progress=moveProgress?.takeIf{it.batchId==id}
                    Text(progress?.label ?: "Проверка и завершение перемещения",style=MaterialTheme.typography.bodyMedium)
                    if (progress?.awaitingConsent == true)
                        Text("Откройте Arcanum и подтвердите системный запрос для проверенных файлов.",
                            style=MaterialTheme.typography.bodySmall)
                    if(progress!=null && progress.total>0) {
                        Text("${progress.done} / ${progress.total}")
                        TransferProgressBar((progress.done.toFloat()/progress.total).coerceIn(0f,1f))
                    }
                    if (progress != null && active != null && onPauseMove != null) {
                        TextButton(onClick = { if (isAuthorized()) onPauseMove(id) }) { Text("Пауза") }
                    } else if (progress != null && serviceError?.batchId == id && onRetryMove != null) {
                        TextButton(onClick = { if (isAuthorized()) onRetryMove(id) }) { Text("Продолжить перенос") }
                    }
                }
                if(settled && work==0 && value.moveWaitingCount==0 && value.duplicateCount==0 && handled==value.totalCount && value.totalCount>0){
                    if(onContinueImport!=null)Button(onClick={if(isAuthorized())onContinueImport()},modifier=Modifier.fillMaxWidth(),enabled=!busy){Icon(Icons.Outlined.Add,null);Spacer(Modifier.width(6.dp));Text("Продолжить импорт")}
                    if(onContinueImport!=null)OutlinedButton(onClick=onClose,modifier=Modifier.fillMaxWidth(),enabled=!busy){Text("В медиатеку")}
                    else Button(onClick=onClose,modifier=Modifier.fillMaxWidth()){Text("В медиатеку")}
                }
                if (settled && work == 0 && value.runState == "READY") {
                    nextMove?.let { row ->
                        val mediaSource=row.sourceUri.startsWith("content://media/") && android.os.Build.VERSION.SDK_INT>=30
                        val documentSource=supportedMoveDocument(context,android.net.Uri.parse(row.sourceUri))
                        if (onFinishMove != null && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL && (mediaSource || documentSource)) {
                            if (!row.sourceUri.startsWith("content://media/")) Text(row.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Button(onClick = { if (isAuthorized()) onFinishMove(row) },
                                enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Завершить перенос") }
                        }
                    }
                    retainable?.let { row ->
                        if (onSkipMove != null && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
                            TextButton(onClick = { if (isAuthorized()) skipDecision = row }, enabled = !busy) {
                                Text("Оставить исходник и продолжить")
                            }
                    }
                    if (value.mode == "MOVE" && value.moveWaitingCount > value.duplicateCount &&
                        nextMove == null && retainable == null && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL)
                        Text("Требуется проверка переноса",
                            style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if(active!=null)Button(onClick=onClose,modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp)){Text("Продолжить в фоне")}
                    if (value.runState == "READY" && active != null)
                        FilledTonalIconButton(onClick={action {onPause(id)}},enabled=!busy){Icon(Icons.Outlined.Pause,stringResource(R.string.import_pause))}
                    if(onCancelQueued!=null && settled && value.queuedCount>0)
                        TextButton(enabled=!busy,onClick={cancelRemainder=true}) {Text("Отменить остаток")}
                    if (settled && work > 0)
                        Button(onClick = { if(runtime.execution.value==execution && execution.idle(id))action { onResume(id) } }, enabled = !busy) {
                            Text(stringResource(R.string.import_resume))
                        }
                }
            } else if (!error) CircularProgressIndicator()
            }
            }
                val currentId=active?.progress?.itemId
                val unresolved=page.filter { it.id!=currentId && it.state!="FAILED" && (it.state !in setOf("COMPLETED","SOURCE_RETAINED","SKIPPED") || (it.state=="SOURCE_RETAINED" && it.errorCode=="SOURCE_DELETE_NOT_ENABLED")) }
                val doneRows=page.filter { it.id!=currentId && it.state in setOf("COMPLETED","SOURCE_RETAINED") && !(it.state=="SOURCE_RETAINED" && it.errorCode=="SOURCE_DELETE_NOT_ENABLED") }
                if(issues.isNotEmpty())item {Text("Пропуски и ошибки",style=MaterialTheme.typography.titleMedium)}
                items(issues.filter{it.id!=currentId},key={"issue:"+it.id}){row->
                    val detail=importIssue(row.state,row.errorCode)
                    val failed=row.state=="FAILED"
                    val tint=if(failed)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
                                Icon(if(failed)Icons.Outlined.ErrorOutline else if(row.errorCode=="DUPLICATE_SKIPPED_IN_TRASH")Icons.Outlined.DeleteOutline else Icons.Outlined.Info,null,tint=tint)
                                Column(Modifier.weight(1f)){
                                    Text(row.originalName,style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Text(detail.first,color=tint,style=MaterialTheme.typography.labelLarge)
                                    Text(detail.second,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if(failed){
                                CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry),enabled=!busy && settled){action{onRetry(id,row.id)}}
                                if(row.errorCode in setOf("SOURCE_PERMISSION","SOURCE_UNAVAILABLE"))TextButton(onClick={if(isAuthorized())onRegrant(row)},enabled=!busy && settled){Text(stringResource(R.string.import_regrant))}
                            }
                        }
                    }
                }
                if(unresolved.isNotEmpty()) item {
                    TransferSection("В очереди",unresolved.size,showWaiting){showWaiting=!showWaiting}
                }
                items(if(showWaiting)unresolved else unresolved.filter{it.state in setOf("FAILED","DUPLICATE_PENDING","DUPLICATE_SKIPPING") || (it.state=="CATALOG_COMMITTED" && it.errorCode!=null)}, key = { it.id }) { item ->
                    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp)) { Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Icon(if(item.state=="FAILED")Icons.Outlined.ErrorOutline else Icons.Outlined.Schedule,null,tint=if(item.state=="FAILED")MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            Column(Modifier.weight(1f)) {
                                Text(item.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
                                Text(stringResource(importStatus(item, value?.mode)), style = MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if(item.errorCode!=null)Text(importIssue(item.state,item.errorCode).second,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        if(item.seriesIssue!=null)ErrorNotice("Номер не назначен")
                        if (item.state == "FAILED" || (item.state == "CATALOG_COMMITTED" && item.errorCode != null)) {
                            CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry),enabled=!busy && settled){action {onRetry(id,item.id)}}
                        }
                        if (item.state == "FAILED" && item.errorCode in setOf("SOURCE_PERMISSION", "SOURCE_UNAVAILABLE")) {
                            TextButton(onClick = { if (isAuthorized()) onRegrant(item) }, enabled = !busy && settled) {
                                Text(stringResource(R.string.import_regrant))
                            }
                        }
                        if (item.state == "DUPLICATE_PENDING") {
                            TextButton(onClick = { if (isAuthorized()) duplicateDecision = item },
                                enabled = !busy && settled && value?.runState == "READY") {
                                Text(stringResource(R.string.import_keep_both))
                            }
                        }
                        if(onSkipDuplicate!=null && TransferAcceptance.PRIVATE_SOURCE_REMOVAL &&
                            (item.state=="DUPLICATE_SKIPPING" || (item.state=="DUPLICATE_PENDING" && item.errorCode in setOf("DUPLICATE_ACTIVE","DUPLICATE_IN_TRASH")))) {
                            TextButton(enabled=!busy && settled && value?.runState=="READY",onClick={if(isAuthorized())duplicateSkip=item}) {
                                Text(if(item.state=="DUPLICATE_SKIPPING")"Завершить пропуск" else "Пропустить дубликат")
                            }
                        }
                    } }
                }
                if(doneRows.isNotEmpty()) item {
                    TransferSection("Обработано",value?.let{it.completedCount+it.retainedCount} ?: 0,showFinished){showFinished=!showFinished}
                }
                if(showFinished)items(doneRows,key={it.id}) { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                            Icon(if(item.state=="COMPLETED")Icons.Outlined.CheckCircle else Icons.Outlined.Info,null,
                                tint=MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.originalName,maxLines=1,overflow=TextOverflow.Ellipsis)
                                Text(stringResource(importStatus(item,value?.mode)),style=MaterialTheme.typography.bodySmall)
                                if(item.seriesIssue!=null)ErrorNotice("Номер не назначен")
                            }
                        }
                    }
                }
                if(page.size<(value?.totalCount ?: 0) || issues.size<(value?.let{it.skippedCount+it.failedCount} ?: 0))item {
                    TextButton(onClick={itemLimit=(itemLimit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}) {Text("Показать ещё")}
                }
            }
        }
    }
    skipDecision?.let { expected ->
        ArcanumAlertDialog(onDismissRequest = { skipDecision = null },
            title = { Text("Оставить исходник?") },
            text = { Text("${expected.originalName}\n\nФайл останется и в исходной папке, и в Аркануме. Очередь продолжится; этот файл не будет засчитан как перемещённый.") },
            confirmButton = { PrimaryAction(onClick = {
                skipDecision = null
                if (onSkipMove != null) action { onSkipMove(expected) }
            }) { Text("Оставить и продолжить") } },
            dismissButton = { SecondaryAction(onClick = { skipDecision = null }) { Text("Отмена") } })
    }
    if(cancelRemainder)ArcanumAlertDialog(destructive=true,onDismissRequest={cancelRemainder=false},title={Text("Отменить необработанные файлы?")},
        text={Text("Файлы, которые ещё не начали обрабатываться, будут исключены из очереди. Уже сохранённые материалы, исходники и частичные файлы останутся.")},
        confirmButton={PrimaryAction(destructive=true,onClick={
            cancelRemainder=false
            val id=selected
            if(id!=null && onCancelQueued!=null)action {onCancelQueued(id)}
        }){Text("Отменить остаток")}},dismissButton={SecondaryAction(onClick={cancelRemainder=false}){Text("Назад")}})
    duplicateSkip?.let {expected->
        var allSkip by remember(expected){mutableStateOf(false)}
        ArcanumAlertDialog(onDismissRequest={duplicateSkip=null},title={Text("Пропустить дубликат?")},
            text={Column {Text("Проверенная существующая копия и внешний исходник останутся. Будет удалена только лишняя внутренняя копия из этой очереди.")
                if(onRemainingDuplicates!=null && ImportPolicyStore(context).read(expected.batchId)==ImportDuplicatePolicy.ASK)Row(verticalAlignment=Alignment.CenterVertically){Checkbox(allSkip,{allSkip=it});Text("Для остальных дубликатов этой операции")}
            }},
            confirmButton={PrimaryAction(onClick={duplicateSkip=null;if(allSkip && onRemainingDuplicates!=null)action {onRemainingDuplicates(expected,ImportDuplicatePolicy.SKIP)} else if(onSkipDuplicate!=null)action {onSkipDuplicate(expected)}}){Text("Пропустить")}},
            dismissButton={SecondaryAction(onClick={duplicateSkip=null}){Text("Назад")}})
    }
    duplicateDecision?.let { expected ->
        ArcanumAlertDialog(onDismissRequest = { duplicateDecision = null },
            title = { Text(stringResource(R.string.import_keep_both)) },
            text = { Column {Text(stringResource(R.string.import_keep_both_notice))
                if(onRemainingDuplicates!=null && ImportPolicyStore(context).read(expected.batchId)==ImportDuplicatePolicy.ASK)Row(verticalAlignment=Alignment.CenterVertically){Checkbox(applyAll,{applyAll=it});Text("Для остальных дубликатов этой операции")}
            } },
            confirmButton = {
                PrimaryAction(onClick = { duplicateDecision = null; action { if(applyAll && onRemainingDuplicates!=null)onRemainingDuplicates(expected,ImportDuplicatePolicy.KEEP_BOTH) else onKeepBoth(expected) } }, enabled = !busy) {
                    Text(stringResource(R.string.import_keep_both))
                }
            },
            dismissButton = { SecondaryAction(onClick = { duplicateDecision = null }) {
                Text(stringResource(R.string.import_cancel))
            } })
    }
}

private fun importStatus(item: ImportItemEntity, mode: String?): Int = when (item.state) {
    "QUEUED" -> R.string.import_state_queued
    "COPYING", "VERIFIED" -> R.string.import_state_working
    "CATALOG_COMMITTED" -> R.string.import_state_committed
    "COMPLETED" -> if (mode == "MOVE") R.string.import_state_moved
        else if (mode == "COPY") R.string.import_state_completed else R.string.import_state_processed
    "SOURCE_RETAINED" -> R.string.import_state_retained
    "DUPLICATE_PENDING","DUPLICATE_SKIPPING" -> R.string.import_state_duplicate
    "SKIPPED" -> R.string.import_state_skipped
    "FAILED" -> when (item.errorCode) {
        "LOW_SPACE" -> R.string.import_state_space
        "SOURCE_PERMISSION", "SOURCE_UNAVAILABLE" -> R.string.import_state_access
        else -> R.string.import_state_failed
    }
    else -> R.string.import_state_failed
}
