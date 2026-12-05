package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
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
    var mode by rememberSaveable(draft.id) { mutableStateOf(if(draft.copyOnly || !TransferAcceptance.PRIVATE_SOURCE_REMOVAL) "COPY" else defaults.getString("export_mode","MOVE").takeIf {it in setOf("COPY","MOVE")} ?: "MOVE") }
    var naming by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_naming","ORIGINAL").takeIf {it in setOf("ORIGINAL","CATALOG")} ?: "ORIGINAL") }
    var layout by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_layout","FLAT").takeIf {it in setOf("FLAT","KIND","CATEGORY","COLLECTION","SERIES")} ?: "FLAT") }
    var conflictPolicy by rememberSaveable(draft.id) { mutableStateOf(defaults.getString("export_conflict","KEEP_BOTH").takeIf {it in setOf("KEEP_BOTH","SKIP")} ?: "KEEP_BOTH") }
    var added by rememberSaveable(draft.id) { mutableStateOf(false) }
    var selected by rememberSaveable(draft.id) { mutableStateOf(draft.initialBatch) }
    var batchRows by remember { mutableStateOf(emptyList<ExportBatchEntity>()) }
    var rows by remember(selected) { mutableStateOf(emptyList<ExportItemEntity>()) }
    var page by remember(selected) { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf<String?>(null) }
    val app=context.applicationContext as ArcanumApplication
    val runs by app.exportRuntime.runs.collectAsState()
    val serviceError by app.exportRuntime.error.collectAsState()
    var confirmMoveBatch by remember { mutableStateOf<String?>(null) }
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
    LaunchedEffect(dao) { dao.batches().collect { if(authorized()) batchRows=it } }
    LaunchedEffect(dao,selected,page) {
        selected?.let { id -> dao.items(id,50,page*50).collect { if(authorized()) rows=it } }
    }
    BackHandler(onBack=onClose)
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
    Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            CatalogAction(Icons.Outlined.ArrowBack,"Назад",onClick=onClose)
            Text("Экспорт",style=MaterialTheme.typography.titleLarge)
        }
        failure?.let { Text(it,color=MaterialTheme.colorScheme.error);CatalogAction(Icons.Outlined.Close,"Закрыть сообщение"){failure=null} }
        if(serviceError?.batchId==selected)serviceError?.let {
            Text("Экспорт приостановлен: "+it.code,color=MaterialTheme.colorScheme.error)
        }
        if(runs.isNotEmpty())Text("Экспорт выполняется, в том числе при свёрнутом приложении.",style=MaterialTheme.typography.bodySmall)
        if((draft.mediaIds.isNotEmpty() || draft.selectionId!=null) && !added) {
            Text("Выбрано: ${draftTotals.count} · ${Formatter.formatFileSize(context,draftTotals.bytes)}")
            if(draft.copyOnly) Text("Для передачи создаётся проверенная копия в выбранной папке. Исходник не удаляется.")
            if(!draft.copyOnly && TransferAcceptance.PRIVATE_SOURCE_REMOVAL) Row { FilterChip(mode=="MOVE",{mode="MOVE"},{Text("Переместить")});Spacer(Modifier.width(8.dp));FilterChip(mode=="COPY",{mode="COPY"},{Text("Копировать")}) }
            if(mode=="MOVE") Text("После проверки внешнего файла внутренний оригинал и его каталожные связи будут удалены. История экспорта сохранится.",style=MaterialTheme.typography.bodySmall)
            Row { FilterChip(naming=="ORIGINAL",{naming="ORIGINAL"},{Text("Исходное имя")});Spacer(Modifier.width(8.dp));FilterChip(naming=="CATALOG",{naming="CATALOG"},{Text("Название каталога")}) }
            Row { listOf("FLAT" to "В одну папку","KIND" to "По типу","CATEGORY" to "По категории").forEach { (id,label) ->
                FilterChip(layout==id,{layout=id},{Text(label)},modifier=Modifier.weight(1f))
            } }
            Row {
                listOf("COLLECTION" to "По коллекции","SERIES" to "По сериалу / сезону").forEach {(id,label)->
                    FilterChip(layout==id,{layout=id},{Text(label)},modifier=Modifier.weight(1f))
                }
            }
            Text("При совпадении имени")
            Row {
                FilterChip(conflictPolicy=="KEEP_BOTH",{conflictPolicy="KEEP_BOTH"},{Text("Оба файла")})
                FilterChip(conflictPolicy=="SKIP",{conflictPolicy="SKIP"},{Text("Пропустить")})
            }
            if(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)FilterChip(conflictPolicy=="REPLACE_BACKUP",
                {conflictPolicy="REPLACE_BACKUP"},{Text("Заменить с резервной копией")})
            if(conflictPolicy=="REPLACE_BACKUP")Text("Существующий файл будет переименован в резервный. Новый файл займёт исходное имя. Резерв остаётся в выбранной папке.",style=MaterialTheme.typography.bodySmall)
            Text("Правило действует для всей очереди. Запущенная очередь продолжается в фоне. После остановки процесса продолжите явно.",style=MaterialTheme.typography.bodySmall)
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
        if(selected==null) {
            Text("Журнал экспорта",style=MaterialTheme.typography.titleMedium)
            if(batchRows.isEmpty()) Text("Экспорт ещё не выполнялся")
            LazyColumn(Modifier.weight(1f)) { items(batchRows,key={it.id}) { batch ->
                OutlinedCard(onClick={if(authorized()) selected=batch.id},modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) { Text(if(batch.mode=="COPY") "Копирование" else "Перенос");Text(exportBatchLabel(batch.state)) }
                }
            } }
        } else {
            val id=requireNotNull(selected)
            val state=batchRows.firstOrNull { it.id==id }?.state
            Text(exportBatchLabel(if(state=="RUNNING" && runs.none {it.batchId==id}) "PAUSED" else state ?: "PAUSED"))
            Row {
                val move=batchRows.firstOrNull {it.id==id}?.mode=="MOVE"
                Button(enabled=runs.isEmpty() && state in setOf("PAUSED","RUNNING") &&
                    (!move || TransferAcceptance.PRIVATE_SOURCE_REMOVAL),onClick={
                    if(!authorized()) return@Button
                    if(move)confirmMoveBatch=id else startBatch(id)
                }) { Text("Продолжить") }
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
            Text("Отмена не удаляет уже записанные или частичные файлы.",style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)) { items(rows,key={it.id}) { row ->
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
            } }
            Row {
                CatalogAction(Icons.Outlined.ChevronLeft,"Предыдущие",enabled=page>0){page--}
                CatalogAction(Icons.Outlined.ChevronRight,"Следующие",enabled=rows.size==50){page++}
                CatalogAction(Icons.Outlined.List,"Все операции"){selected=null}
            }
        }
    }
    confirmMoveBatch?.let { id ->
        AlertDialog(onDismissRequest={confirmMoveBatch=null},title={Text("Переместить файлы наружу?")},
            text={Text("После проверки файла в выбранной папке внутренний оригинал будет удалён из Арканума вместе с его связями и аннотациями. История экспорта останется.")},
            confirmButton={TextButton(onClick={confirmMoveBatch=null;startBatch(id)}) {Text("Переместить")}},
            dismissButton={TextButton(onClick={confirmMoveBatch=null}) {Text("Отмена")}})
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
