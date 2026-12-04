package com.domenota.arcanum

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
    onChooseFolder: () -> Unit,onClose: () -> Unit) {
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
    var running by remember { mutableStateOf<Job?>(null) }
    var pendingClose by remember { mutableStateOf(false) }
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
    fun close() { if(running?.isActive==true) pendingClose=true else onClose() }
    BackHandler(onBack=::close)
    DisposableEffect(Unit) { onDispose { running?.cancel() } }
    fun action(block: suspend () -> Unit) {
        if(!authorized()) return
        scope.launch { try { if(!authorized()) throw ImportAccessDenied();block() }
            catch(c: CancellationException) { throw c }
            catch(_: Exception) { failure="Операция остановлена. Проверьте права, файлы и журнал." } }
    }
    fun startBatch(id: String) {
        if(!authorized() || running?.isActive==true)return
        running=scope.launch {
            try {
                check(dao.setState(id,"RUNNING")==1)
                val coordinator=ExportCoordinator(context,catalog,authorized)
                while(authorized() && dao.batch(id)?.state=="RUNNING") coordinator.drain(id)
            } catch(c: CancellationException) { throw c }
            catch(_: Exception) { failure="Экспорт приостановлен. Проверьте назначение, исходник и журнал." }
            finally { running=null }
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row { TextButton(onClick=::close) { Text("Назад") };Text("Экспорт",style=MaterialTheme.typography.titleLarge) }
        failure?.let { Text(it,color=MaterialTheme.colorScheme.error);TextButton(onClick={failure=null}) {Text("Закрыть сообщение")} }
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
            Text("Правило действует для всей очереди. Выполнение пока приложение открыто; после блокировки продолжите явно.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=onChooseFolder) { Text(if(draft.folder==null) "Выбрать папку" else "Выбрать другую папку") }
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
                    dao.enqueue(draft.id,tree.toString(),if(draft.copyOnly)"COPY" else mode,naming,layout,draft.mediaIds,names,System.currentTimeMillis(),authorized,conflictPolicy)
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
            Text(exportBatchLabel(state ?: "PAUSED"))
            Row {
                val move=batchRows.firstOrNull {it.id==id}?.mode=="MOVE"
                Button(enabled=running?.isActive!=true && state !in setOf("FINISHED","CANCELLED","REVIEW_REQUIRED") &&
                    (!move || TransferAcceptance.PRIVATE_SOURCE_REMOVAL),onClick={
                    if(!authorized()) return@Button
                    if(move)confirmMoveBatch=id else startBatch(id)
                }) { Text("Продолжить") }
                TextButton(onClick={ action { dao.setState(id,"PAUSED");running?.cancel() } }) { Text("Пауза") }
                TextButton(onClick={ action {
                    if(dao.setState(id,"CANCELLED")==1)running?.cancel()
                    else failure="Сначала завершите начатое удаление внутреннего оригинала или приостановите операцию."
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
                                TextButton(onClick={ action { shareExport(context,catalog,row,authorized,false) } }) { Text("Поделиться") }
                                TextButton(onClick={ action { shareExport(context,catalog,row,authorized,true) } }) { Text("Открыть") }
                            }
                        }
                        if(row.state=="REVIEW_REQUIRED") Text("Результат провайдера не определён. Не повторяйте удаление или запись; сверяйте папку и журнал.",color=MaterialTheme.colorScheme.error)
                    }
                }
            } }
            Row {
                TextButton(enabled=page>0,onClick={page--}) {Text("Предыдущие")}
                TextButton(enabled=rows.size==50,onClick={page++}) {Text("Следующие")}
                TextButton(onClick={selected=null}) {Text("Все операции")}
            }
        }
    }
    confirmMoveBatch?.let { id ->
        AlertDialog(onDismissRequest={confirmMoveBatch=null},title={Text("Переместить файлы наружу?")},
            text={Text("После проверки файла в выбранной папке внутренний оригинал будет удалён из Арканума вместе с его связями и аннотациями. История экспорта останется.")},
            confirmButton={TextButton(onClick={confirmMoveBatch=null;startBatch(id)}) {Text("Переместить")}},
            dismissButton={TextButton(onClick={confirmMoveBatch=null}) {Text("Отмена")}})
    }
    if(pendingClose) AlertDialog(onDismissRequest={pendingClose=false},title={Text("Приостановить экспорт?")},
        text={Text("Частичный файл останется для безопасного продолжения.")},
        confirmButton={TextButton(onClick={running?.cancel();pendingClose=false;onClose()}) {Text("Приостановить и выйти")}},
        dismissButton={TextButton(onClick={pendingClose=false}) {Text("Остаться")}})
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
