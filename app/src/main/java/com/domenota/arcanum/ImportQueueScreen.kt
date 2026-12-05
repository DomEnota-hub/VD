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
private fun CurrentImportProgress(progress: ImportProgress?) {
    val context = LocalContext.current
    if (progress != null) {
        val done = Formatter.formatFileSize(context, progress.copiedBytes)
        val total = progress.expectedBytes
        Text(if (total == null) stringResource(R.string.import_current_unknown, done)
            else stringResource(R.string.import_current_known, done, Formatter.formatFileSize(context, total)),
            style = MaterialTheme.typography.bodySmall)
        if (total != null && total > 0) {
            val fraction = (progress.copiedBytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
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
    onAutoFinish: ((ImportItemEntity)->Unit)?=null
) {
    var selected by remember(initialBatch) { mutableStateOf(initialBatch) }
    var batches by remember(dao) { mutableStateOf(emptyList<ImportBatchEntity>()) }
    var batchBefore by remember(dao) { mutableStateOf<ImportBatchEntity?>(null) }
    var batchHistory by remember(dao) { mutableStateOf(emptyList<ImportBatchEntity?>()) }
    var duplicateDecision by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var duplicateSkip by remember(selected){mutableStateOf<ImportItemEntity?>(null)}
    var cancelRemainder by remember(selected){mutableStateOf(false)}
    var summary by remember(selected) { mutableStateOf<ImportBatchProgress?>(null) }
    var nextMove by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var retainable by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var skipDecision by remember(selected) { mutableStateOf<ImportItemEntity?>(null) }
    var page by remember(selected) { mutableStateOf(emptyList<ImportItemEntity>()) }
    var after by remember(selected) { mutableIntStateOf(-1) }
    var history by remember(selected) { mutableStateOf(emptyList<Int>()) }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val runs by runtime.runs.collectAsState()
    val serviceError by runtime.error.collectAsState()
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
    BackHandler { if (selected != null) selected = null else onClose() }
    LaunchedEffect(dao, batchBefore, revision) {
        try {
            requireAccess()
            dao.observeBatchPage(batchBefore).collect { requireAccess(); batches = it }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { error = true }
    }
    LaunchedEffect(dao, selected, after, revision) {
        val id = selected ?: return@LaunchedEffect
        summary = null
        page = emptyList()
        try {
            // Coalesce Room invalidations by polling bounded projections; progress
            // bytes are already throttled in the process-local service registry.
            while (true) {
                requireAccess()
                val value = dao.observeProgress(id).first()
                val rows = dao.pageItems(id, after, 50)
                val pending = if (value?.mode == "MOVE" && onFinishMove != null) dao.nextMoveConfirmation(id) else null
                val keep = if (value?.mode == "MOVE" && onSkipMove != null) dao.nextMoveRetainable(id) else null
                requireAccess()
                summary = value
                page = rows
                nextMove = pending
                retainable = keep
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
                AndroidMoveSources(context,com.domenota.arcanum.database.SourceRemovalRoute.DOCUMENT).hasDocumentWrite(candidate.sourceUri)) &&
            TransferAcceptance.EXTERNAL_SOURCE_REMOVAL && value!=null && value.runState=="READY" &&
            value.queuedCount+value.copyingCount+value.verifiedCount+value.committedCount==0 &&
            value.duplicateCount==0 && runs.none{it.batchId==selected} && isAuthorized())onAutoFinish?.invoke(candidate)
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.import_queue_title), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f))
            CatalogAction(Icons.Outlined.ArrowBack,stringResource(R.string.import_previous),modifier=Modifier.testTag("import_queue_back")){if(selected!=null)selected=null else onClose()}
        }
        if (error) {
            Text(stringResource(R.string.import_read_error), color = MaterialTheme.colorScheme.error)
            CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry)){error=false;revision++}
        }
        val id = selected
        if (id == null) {
            Text(stringResource(R.string.import_batch_page, batchHistory.size + 1), style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(batches, key = { it.id }) { batch ->
                    OutlinedCard(onClick = { selected = batch.id }) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(batch.createdAt)) +
                                " " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(batch.createdAt)))
                            Text(stringResource(if (batch.mode == "COPY") R.string.import_copy else R.string.import_move))
                            if (runs.any { it.batchId == batch.id }) Text(stringResource(R.string.import_running))
                            else if (batch.runState == "PAUSED") Text(stringResource(R.string.import_paused))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CatalogAction(Icons.Outlined.ChevronLeft,stringResource(R.string.import_previous),enabled=batchHistory.isNotEmpty() && !busy){batchBefore=batchHistory.last();batchHistory=batchHistory.dropLast(1)}
                CatalogAction(Icons.Outlined.ChevronRight,stringResource(R.string.import_next),enabled=batches.size==30 && !busy){batchHistory=batchHistory+batchBefore;batchBefore=batches.last()}
            }
        } else {
            val active = runs.firstOrNull { it.batchId == id }
            val value = summary
            if (serviceError?.batchId == id) Text(stringResource(R.string.import_service_error),
                color = MaterialTheme.colorScheme.error)
            if (value != null) {
                val handled = value.completedCount + value.retainedCount + value.failedCount + value.duplicateCount + value.skippedCount
                Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text("$handled / ${value.totalCount}",style=MaterialTheme.typography.headlineSmall)
                        Text(Formatter.formatFileSize(context,value.publishedBytes) + if(value.unknownSizeCount==0) " / "+Formatter.formatFileSize(context,value.knownSourceBytes) else "",
                            style=MaterialTheme.typography.bodySmall)
                        val total=value.knownSourceBytes
                        if(value.unknownSizeCount==0 && total>0) {
                            val partial=active?.progress?.takeIf{it.phase=="COPYING"}?.copiedBytes ?: 0L
                            val fraction=((value.publishedBytes.toDouble()+partial.toDouble())/total.toDouble()).toFloat().coerceIn(0f,1f)
                            LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth())
                        } else if(active!=null)LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                Text(stringResource(if (value.mode == "MOVE") R.string.import_move_counts else R.string.import_counts,
                    value.completedCount, value.retainedCount, value.failedCount, value.duplicateCount),
                    style = MaterialTheme.typography.bodySmall)
                if(value.skippedCount>0)Text("Пропущено: ${value.skippedCount}",style=MaterialTheme.typography.bodySmall)
                if (value.unknownSizeCount > 0) Text(stringResource(R.string.import_unknown_count, value.unknownSizeCount))
                if (value.runState == "PAUSED") Text(stringResource(R.string.import_paused))
                val work = value.queuedCount + value.copyingCount + value.verifiedCount + value.committedCount
                
                if (active == null && work == 0 && value.runState == "READY") {
                    nextMove?.let { row ->
                        if (onFinishMove != null && TransferAcceptance.EXTERNAL_SOURCE_REMOVAL) {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (value.runState == "READY" && active != null)
                        CatalogAction(Icons.Outlined.Pause,stringResource(R.string.import_pause),enabled=!busy){action {onPause(id)}}
                    if(onCancelQueued!=null && active==null && value.queuedCount>0)
                        TextButton(enabled=!busy,onClick={cancelRemainder=true}) {Text("Отменить остаток")}
                    if (active == null && work > 0)
                        Button(onClick = { action { onResume(id) } }, enabled = !busy) {
                            Text(stringResource(R.string.import_resume))
                        }
                }
            } else if (!error) CircularProgressIndicator()
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(page, key = { it.id }) { item ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(item.originalName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(importStatus(item, value?.mode)), style = MaterialTheme.typography.bodySmall)
                        if(item.seriesIssue!=null)Text("Номер серии не назначен",
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
                        if (item.state == "FAILED" || (item.state == "CATALOG_COMMITTED" && item.errorCode != null)) {
                            CatalogAction(Icons.Outlined.Refresh,stringResource(R.string.import_retry),enabled=!busy && active==null){action {onRetry(id,item.id)}}
                        }
                        if (item.state == "FAILED" && item.errorCode in setOf("SOURCE_PERMISSION", "SOURCE_UNAVAILABLE")) {
                            TextButton(onClick = { if (isAuthorized()) onRegrant(item) }, enabled = !busy && active == null) {
                                Text(stringResource(R.string.import_regrant))
                            }
                        }
                        if (item.state == "DUPLICATE_PENDING") {
                            TextButton(onClick = { if (isAuthorized()) duplicateDecision = item },
                                enabled = !busy && active == null && value?.runState == "READY") {
                                Text(stringResource(R.string.import_keep_both))
                            }
                        }
                        if(onSkipDuplicate!=null && TransferAcceptance.PRIVATE_SOURCE_REMOVAL &&
                            (item.state=="DUPLICATE_SKIPPING" || (item.state=="DUPLICATE_PENDING" && item.errorCode in setOf("DUPLICATE_ACTIVE","DUPLICATE_IN_TRASH")))) {
                            TextButton(enabled=!busy && active==null && value?.runState=="READY",onClick={if(isAuthorized())duplicateSkip=item}) {
                                Text(if(item.state=="DUPLICATE_SKIPPING")"Завершить пропуск" else "Пропустить дубликат")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CatalogAction(Icons.Outlined.ChevronLeft,stringResource(R.string.import_previous),enabled=history.isNotEmpty() && !busy){after=history.last();history=history.dropLast(1)}
                CatalogAction(Icons.Outlined.ChevronRight,stringResource(R.string.import_next),enabled=page.size==50 && !busy){history=history+after;after=page.last().ordinal}
            }
        }
    }
    skipDecision?.let { expected ->
        AlertDialog(onDismissRequest = { skipDecision = null },
            title = { Text("Оставить исходник?") },
            text = { Text("${expected.originalName}\n\nФайл останется и в исходной папке, и в Аркануме. Очередь продолжится; этот файл не будет засчитан как перемещённый.") },
            confirmButton = { TextButton(onClick = {
                skipDecision = null
                if (onSkipMove != null) action { onSkipMove(expected) }
            }) { Text("Оставить и продолжить") } },
            dismissButton = { TextButton(onClick = { skipDecision = null }) { Text("Отмена") } })
    }
    if(cancelRemainder)AlertDialog(onDismissRequest={cancelRemainder=false},title={Text("Отменить необработанные файлы?")},
        text={Text("Файлы, которые ещё не начали обрабатываться, будут исключены из очереди. Уже сохранённые материалы, исходники и частичные файлы останутся.")},
        confirmButton={TextButton(onClick={
            cancelRemainder=false
            val id=selected
            if(id!=null && onCancelQueued!=null)action {onCancelQueued(id)}
        }){Text("Отменить остаток")}},dismissButton={TextButton(onClick={cancelRemainder=false}){Text("Назад")}})
    duplicateSkip?.let {expected->
        AlertDialog(onDismissRequest={duplicateSkip=null},title={Text("Пропустить дубликат?")},
            text={Text("Проверенная существующая копия и внешний исходник останутся. Будет удалена только лишняя внутренняя копия из этой очереди.")},
            confirmButton={TextButton(onClick={duplicateSkip=null;if(onSkipDuplicate!=null)action {onSkipDuplicate(expected)}}){Text("Пропустить")}},
            dismissButton={TextButton(onClick={duplicateSkip=null}){Text("Назад")}})
    }
    duplicateDecision?.let { expected ->
        AlertDialog(onDismissRequest = { duplicateDecision = null },
            title = { Text(stringResource(R.string.import_keep_both)) },
            text = { Text(stringResource(R.string.import_keep_both_notice)) },
            confirmButton = {
                Button(onClick = { duplicateDecision = null; action { onKeepBoth(expected) } }, enabled = !busy) {
                    Text(stringResource(R.string.import_keep_both))
                }
            },
            dismissButton = { TextButton(onClick = { duplicateDecision = null }) {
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
