package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

@Composable
internal fun ExportScreen(draft: ExportDraft,catalog: CatalogDatabase,authorized: () -> Boolean,
    onChooseFolder: () -> Unit,onClose: () -> Unit,onStartBatch: (String)->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val defaults=remember(context){transferPrefs(context)}
    var mode by rememberSaveable(draft.id) { mutableStateOf(if(draft.copyOnly || !TransferAcceptance.PRIVATE_SOURCE_REMOVAL) "COPY" else defaults.getString("export_mode","COPY").takeIf {it in setOf("COPY","MOVE")} ?: "COPY") }
    var naming by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_naming","ORIGINAL").takeIf {it in setOf("ORIGINAL","CATALOG")} ?: "ORIGINAL") }
    var layout by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_layout","FLAT").takeIf {it in setOf("FLAT","KIND","CATEGORY","COLLECTION","SERIES")} ?: "FLAT") }
    var conflictPolicy by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_conflict","KEEP_BOTH").takeIf {it in setOf("KEEP_BOTH","SKIP")} ?: "KEEP_BOTH") }
    var added by rememberSaveable(draft.id) { mutableStateOf(false) }
    var selected by rememberSaveable(draft.id) { mutableStateOf(draft.initialBatch) }
    var batchRows by remember { mutableStateOf(emptyList<ExportBatchEntity>()) }
    var batchLimit by remember {mutableIntStateOf(50)}
    var currentBatch by remember(selected) {mutableStateOf<ExportBatchEntity?>(null)}
    var rows by remember(selected) { mutableStateOf(emptyList<ExportItemEntity>()) }
    var itemLimit by remember(selected) { mutableIntStateOf(50) }
    var showPending by remember(selected){mutableStateOf(false)}
    var showDone by remember(selected){mutableStateOf(false)}
    var showProblems by remember(selected){mutableStateOf(true)}
    var progress by remember(selected) { mutableStateOf<com.domenota.arcanum.database.ExportProgress?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val app=context.applicationContext as ArcanumApplication
    val runs by app.exportRuntime.runs.collectAsState()
    val serviceError by app.exportRuntime.error.collectAsState()
    var draftTotals by remember(draft.id) {mutableStateOf(SelectionTotals(0,0))}
    val dao=catalog.exportDao()
    LaunchedEffect(draft.id) {
        try {
            if(draft.selectionId!=null)catalog.selectionDao().totals(draft.selectionId).collect {requireCatalogAccess(authorized);draftTotals=it}
            else {
                var bytes=0L;var count=0L
                for(id in draft.mediaIds){requireCatalogAccess(authorized);catalog.mediaDao().find(id)?.let {bytes=Math.addExact(bytes,it.sizeBytes);count++}}
                draftTotals=SelectionTotals(count,bytes)
            }
        }catch(c: CancellationException){throw c}catch(_: Exception){failure="Не удалось проверить выбранные материалы"}
    }
    LaunchedEffect(dao,batchLimit) { dao.historyBatches(batchLimit).collect { if(authorized()) batchRows=it } }
    LaunchedEffect(dao,selected) {selected?.let{id->dao.observeBatch(id).collect{requireCatalogAccess(authorized);currentBatch=it}}}
    LaunchedEffect(dao,selected,itemLimit) {
        selected?.let { id -> dao.items(id,itemLimit,0).collect { requireCatalogAccess(authorized);rows=it } }
    }
    LaunchedEffect(dao,selected) {
        selected?.let { id -> dao.observeProgress(id).collect { requireCatalogAccess(authorized);progress=it } }
    }
    BackHandler { if(selected!=null)selected=null else onClose() }
    fun action(block: suspend () -> Unit) {
        if(!authorized()) return
        scope.launch { try { if(!authorized()) throw ImportAccessDenied();block() }
            catch(c: CancellationException) { throw c }
            catch(_: Exception) { failure="Операция остановлена. Проверьте права, файлы и журнал." } }
    }
    fun startBatch(id: String) {
        if(!authorized() || runs.isNotEmpty())return
        onStartBatch(id)
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            CatalogAction(Icons.Outlined.ArrowBack,"Назад",onClick={if(selected!=null)selected=null else onClose()})
            Text("Экспорт",style=MaterialTheme.typography.titleLarge)
        }
        failure?.let { Text(it,color=MaterialTheme.colorScheme.error);CatalogAction(Icons.Outlined.Close,"Закрыть сообщение"){failure=null} }
        if(serviceError?.batchId==selected)serviceError?.let {
            Text("Экспорт приостановлен: "+it.code,color=MaterialTheme.colorScheme.error)
        }
        if(runs.isNotEmpty())Text("Выполняется",style=MaterialTheme.typography.bodySmall)
        val editing = (draft.mediaIds.isNotEmpty() || draft.selectionId!=null) && !added
        if(editing) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Выбрано: ${draftTotals.count} · ${Formatter.formatFileSize(context,draftTotals.bytes)}")
            if(!draft.copyOnly && TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
                SettingsChoiceRow("Операция",mode,listOf("COPY" to "Копировать","MOVE" to "Переместить"),authorized()){mode=it}
            if(mode=="MOVE") Text("Внутренние оригиналы и связи будут удалены после проверки.",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
            SettingsChoiceRow("Имя файла",naming,listOf("ORIGINAL" to "Исходное","CATALOG" to "Название каталога"),authorized()){naming=it}
            SettingsChoiceRow("Структура",layout,listOf("FLAT" to "В одну папку","KIND" to "По типу","CATEGORY" to "По категории",
                "COLLECTION" to "По коллекции","SERIES" to "По циклу / сезону"),authorized()){layout=it}
            SettingsChoiceRow("При совпадении имени",conflictPolicy,buildList {
                add("KEEP_BOTH" to "Переименовать");add("SKIP" to "Пропустить")
                if(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)add("REPLACE_BACKUP" to "Заменить с резервной копией")
            },authorized()){conflictPolicy=it}
            if(conflictPolicy=="REPLACE_BACKUP")Text("Предыдущий файл сохранится под резервным именем.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=onChooseFolder) {
                androidx.compose.material3.Icon(Icons.Outlined.FolderOpen,null);Spacer(Modifier.width(8.dp))
                Text(if(draft.folder==null) "Выбрать папку" else "Выбрать другую папку")
            }
            Button(enabled=draft.folder!=null,onClick={ action {
                val tree=requireNotNull(draft.folder)
                val rights=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                require(draft.flags and rights==rights)
                context.contentResolver.takePersistableUriPermission(tree,rights)
                withContext(Dispatchers.IO) { SafExportFolder(context,tree) }
                fun name(media: MediaEntity): String {
                    val suffix=media.originalName.substringAfterLast('.',"").takeIf {it.length in 1..12 && it.all(Char::isLetterOrDigit)}
                    val base=if(naming=="ORIGINAL")media.originalName else media.title.ifBlank {media.originalName}
                    return exportFileName(if(suffix!=null && !base.endsWith(".$suffix",ignoreCase=true))"$base.$suffix" else base)
                }
                val session=draft.selectionId
                if(session!=null)dao.enqueueSelection(draft.id,tree.toString(),if(draft.copyOnly)"COPY" else mode,naming,layout,session,System.currentTimeMillis(),authorized,conflictPolicy,::name)
                else {
                    val names=draft.mediaIds.map {name(requireNotNull(catalog.mediaDao().find(it)))}
                    dao.enqueue(draft.id,tree.toString(),if(draft.copyOnly)"COPY" else mode,naming,layout,draft.mediaIds,names,System.currentTimeMillis(),conflictPolicy,authorized)
                }
                selected=draft.id;added=true
            } }) { Text("Добавить в очередь") }
        }
        if(!editing && selected==null) {
            Text("Журнал экспорта",style=MaterialTheme.typography.titleMedium)
            if(batchRows.isEmpty()) Text("Экспорт ещё не выполнялся")
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                val pending=batchRows.filter{it.state in setOf("RUNNING","PAUSED","REVIEW_REQUIRED")}
                val finished=batchRows.filterNot{it in pending}
                if(pending.isNotEmpty())item {Text("Активные",style=MaterialTheme.typography.titleSmall)}
                items(pending,key={it.id}) {batch->ExportHistoryCard(dao,batch,authorized,runs.any{it.batchId==batch.id}){selected=batch.id}}
                if(finished.isNotEmpty())item {Text("История",style=MaterialTheme.typography.titleSmall)}
                items(finished,key={it.id}) {batch->ExportHistoryCard(dao,batch,authorized,false){selected=batch.id}}
                if(batchRows.size==batchLimit && batchLimit<Int.MAX_VALUE)item {
                    TextButton(onClick={batchLimit=(batchLimit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}){Text("Показать ещё")}
                }
            }
        } else if(!editing) {
            val id=requireNotNull(selected)
            val state=currentBatch?.state
            val activeProgress=runs.firstOrNull{it.batchId==id}?.progress
            var activeRow by remember(activeProgress?.itemId){mutableStateOf<ExportItemEntity?>(null)}
            LaunchedEffect(activeProgress?.itemId) {
                val key=activeProgress?.itemId
                if(key!=null && authorized())activeRow=dao.item(key).takeIf{authorized() && it?.batchId==id}
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Card(Modifier.fillMaxWidth(),shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text(exportBatchLabel(if(state=="RUNNING" && runs.none {it.batchId==id}) "PAUSED" else state ?: "PAUSED"))
                    progress?.let { p ->
                        TransferSummaryRing(if(p.total>0)p.processed.toFloat()/p.total else null,
                            p.total>0 && p.processed==p.total && p.retained==0 && p.review==0 && p.skipped==0,
                            if(p.total>0 && p.processed==p.total)"Обработка завершена" else "Экспорт",
                            "${p.processed} из ${p.total} файлов")
                        Text("Сохранено: "+Formatter.formatFileSize(context,p.publishedBytes),style=MaterialTheme.typography.bodySmall)
                        if(p.retained>0)Text("Исходники сохранены: ${p.retained}")
                        if(p.skipped>0)Text("Пропущено: ${p.skipped}")
                        if(p.review>0)Text("Требуется проверка: ${p.review}",color=MaterialTheme.colorScheme.error)
                    }
                }
            }
            if(activeProgress!=null)Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(when(activeProgress.phase) {
                        "SOURCE_CHECK"->"Проверка исходника"
                        "VERIFYING"->"Проверка SHA-256"
                        "PUBLICATION_CHECK"->"Проверка результата"
                        "REMOVING"->"Проверка и удаление"
                        "VERIFIED"->"Сохранено"
                        else->"Копирование"
                    },style=MaterialTheme.typography.labelLarge)
                    activeRow?.let{Text(it.name,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)}
                    if(activeProgress.phase in setOf("COPYING","VERIFYING","VERIFIED"))CurrentImportProgress(activeProgress)
                }
            }
            if(currentBatch?.mode=="MOVE")Text("После проверки экспортированной копии внутренние оригиналы и их связи будут удалены.",style=MaterialTheme.typography.bodySmall)
            Row {
                val move=currentBatch?.mode=="MOVE"
                Button(enabled=runs.isEmpty() && state in setOf("PAUSED","RUNNING") &&
                    (!move || TransferAcceptance.PRIVATE_SOURCE_REMOVAL),onClick={
                    if(!authorized()) return@Button
                    startBatch(id)
                }) { Text(if(move)"Продолжить перенос" else "Продолжить") }
                CatalogAction(Icons.Outlined.Pause,"Пауза",enabled=state=="RUNNING" || runs.any {it.batchId==id},onClick={ action {
                    app.exportPermits.revokeBatch(id)
                    app.exportRuntime.requestStop(id)
                    dao.pauseRunning(id)
                } })
                TextButton(onClick={ action {
                    app.exportPermits.revokeBatch(id)
                    app.exportRuntime.requestStop(id)
                    if(dao.setState(id,"CANCELLED")!=1)failure="Сначала завершите начатое удаление внутреннего оригинала или приостановите операцию."
                } }) { Text("Отменить остаток") }
            }
            }
            }
            val visible=rows.filter{it.id!=activeProgress?.itemId}
            val problems=visible.filter{it.state=="REVIEW_REQUIRED" || (it.errorCode!=null && it.state !in setOf("SKIPPED","SOURCE_RETAINED"))}
            val done=visible.filter{it.state in setOf("COPIED","MOVED","SKIPPED") && it !in problems}
            val pending=visible.filter{it !in problems && it !in done}
                if(problems.isNotEmpty())item {TransferSection("Требуют проверки",problems.size,showProblems){showProblems=!showProblems}}
                val problemRows=if(showProblems)problems else emptyList()
                items(problemRows,key={it.id}) {row->ExportQueueRow(row,context,catalog,authorized,::action)}
                if(pending.isNotEmpty())item {TransferSection("В очереди",pending.size,showPending){showPending=!showPending}}
                if(showPending)items(pending,key={it.id}) {row->ExportQueueRow(row,context,catalog,authorized,::action)}
                if(done.isNotEmpty())item {TransferSection("Обработано",progress?.processed ?: done.size,showDone){showDone=!showDone}}
                if(showDone)items(done,key={it.id}) { row ->
                    ExportQueueRow(row,context,catalog,authorized,::action)
            }
                if(rows.size<(progress?.total ?: 0))item {
                    TextButton(onClick={itemLimit=(itemLimit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}){Text("Показать ещё")}
                }
            }
        }
    }

}
@Composable
private fun ExportQueueRow(row:ExportItemEntity,context:android.content.Context,catalog:CatalogDatabase,
    authorized:()->Boolean,action:(suspend ()->Unit)->Unit) {
                OutlinedCard(Modifier.fillMaxWidth().padding(vertical=3.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text(row.name);Text(exportItemLabel(row.state))
                        if(row.backupUri!=null)Text("Предыдущий файл сохранён: "+Uri.parse(row.backupUri).lastPathSegment,style=MaterialTheme.typography.bodySmall)
                        if(row.state=="SKIPPED")Text(if(row.destinationUri!=null)"Частичный файл оставлен; внутренний оригинал сохранён." else "Оригинал сохранён.",style=MaterialTheme.typography.bodySmall)
                        Text(Formatter.formatFileSize(context,row.copiedBytes),style=MaterialTheme.typography.bodySmall)
                        if(row.state in setOf("COPIED","SOURCE_RETAINED","MOVED") && row.destinationUri!=null) {
                            Row {
                                CatalogAction(Icons.Outlined.Share,"Поделиться"){action {shareExport(context,catalog,row,authorized,false)}}
                                CatalogAction(Icons.Outlined.OpenInNew,"Открыть"){action {shareExport(context,catalog,row,authorized,true)}}
                            }
                        }
                        if(row.state=="REVIEW_REQUIRED") Text("Результат провайдера не определён. Не повторяйте удаление или запись; сверяйте папку и журнал.",color=MaterialTheme.colorScheme.error)
                    }
                }
}

@Composable
private fun ExportHistoryCard(dao:ExportDao,batch:ExportBatchEntity,authorized:()->Boolean,running:Boolean,onOpen:()->Unit) {
    val context=LocalContext.current
    val summary by remember(dao,batch.id){dao.observeProgress(batch.id)}.collectAsState(null)
    Card(onClick={if(authorized())onOpen()},modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.FileUpload,null,tint=MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(if(batch.mode=="COPY")"Копирование" else "Перемещение",style=MaterialTheme.typography.titleSmall)
                Text(android.text.format.DateFormat.getDateFormat(context).format(java.util.Date(batch.createdAt))+
                    " · "+android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(batch.createdAt)),style=MaterialTheme.typography.bodySmall)
                summary?.let{Text("${it.processed} / ${it.total} · "+Formatter.formatFileSize(context,it.publishedBytes),style=MaterialTheme.typography.bodySmall)}
                Text(exportBatchLabel(if(batch.state=="RUNNING" && !running)"PAUSED" else batch.state),style=MaterialTheme.typography.labelMedium)
            }
            Icon(Icons.Outlined.ChevronRight,null)
        }
    }
}

private fun exportBatchLabel(state: String)=when(state) {"RUNNING"->"Выполняется";"FINISHED"->"Завершено";"CANCELLED"->"Остаток отменён";"REVIEW_REQUIRED"->"Требуется проверка";else->"Приостановлено"}
private fun exportItemLabel(state: String)=when(state) {
    "COPIED"->"Скопировано и проверено";"MOVED"->"Перемещено и проверено";"SOURCE_RETAINED"->"Скопировано, внутренний оригинал остался"
    "SKIPPED"->"Пропущено: совпадение имени";"QUEUED"->"В очереди";"CREATING"->"Создание назначения";"RESERVED","COPYING"->"Запись / продолжение"
    "VERIFIED"->"Байты проверены";"PUBLISHING"->"Фиксация назначения";"REVIEW_REQUIRED"->"Требуется проверка результата";else->"Неизвестное состояние"
}
private suspend fun shareExport(context: android.content.Context,catalog: CatalogDatabase,row: ExportItemEntity,
    authorized: () -> Boolean,open: Boolean) {
    requireCatalogAccess(authorized)
    val current=requireNotNull(catalog.exportDao().item(row.id));check(current==row)
    check(row.state in setOf("COPIED","SOURCE_RETAINED","MOVED"))
    val batch=requireNotNull(catalog.exportDao().batch(row.batchId))
    val folder=withContext(Dispatchers.IO) { SafExportFolder(context,Uri.parse(batch.treeUri)) }
    val uri=Uri.parse(requireNotNull(row.destinationUri));folder.owned(uri)
    val mime=withContext(Dispatchers.IO) { folder.inspect(uri).mime }
    val verifiedSize = requireNotNull(row.verifiedSize)
    check(folder.target(uri,verifiedSize) { requireCatalogAccess(authorized) }
        .verify(verifiedSize,requireNotNull(row.verifiedSha256)))
    requireCatalogAccess(authorized)
    val intent=Intent(if(open) Intent.ACTION_VIEW else Intent.ACTION_SEND).apply {
        if(open) setDataAndType(uri,mime) else {type=mime;putExtra(Intent.EXTRA_STREAM,uri)}
        clipData=ClipData.newRawUri("",uri);addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent,if(open) "Открыть экспортированный файл" else "Поделиться экспортированным файлом"))
}
