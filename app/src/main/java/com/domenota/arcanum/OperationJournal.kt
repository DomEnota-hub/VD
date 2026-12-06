package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import java.text.DateFormat
import java.util.Date

private const val HISTORY_WINDOW=30L*24*60*60*1000
@Composable
internal fun OperationJournal(catalog: CatalogDatabase,authorized: ()->Boolean,onImport: ((String)->Unit)?,
    onExportBatch: ((String)->Unit)?,onExport: ((List<String>)->Unit)?,modifier: Modifier=Modifier) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var pruning by remember {mutableStateOf(false)}
    var cleanupMessage by remember {mutableStateOf<String?>(null)}
    suspend fun prune(before: Long): Int=TransferCoordinator.consumer.withLock {
        var count=0
        while(true){
            requireCatalogAccess(authorized)
            val removed=catalog.operationJournalDao().pruneResolved(before,authorized)
            count+=removed
            if(removed==0)break
            yield()
        }
        count
    }
    var now by remember {mutableLongStateOf(System.currentTimeMillis())}
    var kind by rememberNavigationState("journal:kind"){"ALL"}
    var errors by rememberNavigationState("journal:errors"){false}
    var limit by rememberNavigationState("journal:limit"){50}
    var rows by remember {mutableStateOf(emptyList<OperationJournalRow>())}
    var ready by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var clear by remember {mutableStateOf(false)}
    var detail by remember {mutableStateOf<OperationJournalRow?>(null)}
    LaunchedEffect(Unit){while(authorized()){now=System.currentTimeMillis();delay(60_000)}}
    val since=(now-HISTORY_WINDOW).coerceAtLeast(0)
    LaunchedEffect(catalog) {
        try {prune(since)}
        catch(c: CancellationException){throw c}
        catch(_: Exception){cleanupMessage="Не удалось очистить старую историю."}
    }
    LaunchedEffect(catalog,since,kind,errors,limit) {
        try {
            ready=false;failed=false
            catalog.operationJournalDao().observeBatches(since,kind,errors,limit).collect {
                requireCatalogAccess(authorized);rows=it;ready=true
            }
        }catch(c: CancellationException){throw c}
        catch(_: Exception){failed=true}
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                var open by remember{mutableStateOf(false)}
                TextButton(onClick={open=true}) {
                    Text(if(kind=="ALL")"Все операции" else journalKind(kind),maxLines=1)
                    Icon(Icons.Outlined.ArrowDropDown,null)
                }
                ArcanumMenu(open,{open=false}) {
                    listOf("ALL","IMPORT","EXPORT","REMOVAL").forEach {value->
                        ArcanumMenuRow(if(value=="ALL")"Все операции" else journalKind(value),kind==value,
                            {kind=value;limit=50;open=false},{Icon(when(value){"IMPORT"->Icons.Outlined.FileDownload;"EXPORT"->Icons.Outlined.FileUpload;"REMOVAL"->Icons.Outlined.DeleteOutline;else->Icons.Outlined.List},null)})
                    }
                }
            }
            FilterChip(errors,{errors=!errors;limit=50},{Text("Ошибки")})
            IconButton(enabled=!pruning,onClick={clear=true}){Icon(Icons.Outlined.DeleteSweep,"Очистить журнал")}
        }
        cleanupMessage?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
        if(pruning)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(onExport!=null)CatalogAction(Icons.Outlined.FileDownload,"Очереди экспорта"){if(authorized())onExport(emptyList())}
        if(!ready && !failed)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failed)Text("Не удалось загрузить журнал",color=MaterialTheme.colorScheme.error)
        else if(ready && rows.isEmpty())Text("Нет операций по выбранным условиям")
        if(ready)LazyColumn(Modifier.weight(1f),state=rememberedListPosition("journal:$kind:$errors",rows.isNotEmpty()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            val active=rows.filter{it.unfinished}
            val history=rows.filterNot{it.unfinished}
            if(ready && active.isNotEmpty())item {Text("Активные",style=MaterialTheme.typography.titleSmall)}
            if(ready)items(active,key={it.kind+":"+it.id}) {row->
                JournalCard(row,context,authorized){detail=row}
            }
            if(ready && history.isNotEmpty())item {Text("История",style=MaterialTheme.typography.titleSmall)}
            if(ready)items(history,key={it.kind+":"+it.id}) {row->
                JournalCard(row,context,authorized){detail=row}
            }
            if(ready && rows.size==limit && limit<Int.MAX_VALUE)item {
                TextButton(onClick={limit=(limit.toLong()+50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}){Text("Показать ещё")}
            }
        }
    }
    detail?.let {row->
        AlertDialog(onDismissRequest={detail=null},title={Text(journalKind(row.kind))},text={Column {
            Text(row.name)
            Text("Начало: "+DateFormat.getDateTimeInstance().format(Date(row.startedAt)))
            Text("Статус: "+journalState(row.state))
            Text("Размер: "+Formatter.formatFileSize(context,row.bytes.coerceAtLeast(0)))
            row.error?.let {Text("Код: $it")}
        }},confirmButton={TextButton(onClick={
            if(authorized()){
                val batch=row.batchId
                if(batch!=null)when(row.kind){"IMPORT"->onImport?.invoke(batch);"EXPORT"->onExportBatch?.invoke(batch)}
                detail=null
            }
        }){Text(if(row.batchId!=null)"Открыть операцию" else "Закрыть")}},dismissButton={TextButton(onClick={detail=null}){Text("Назад")}})
    }
    if(clear)AlertDialog(onDismissRequest={clear=false},title={Text("Очистить завершённую историю?")},
        text={Text("Удалить завершённые записи журнала? Незавершённые операции и файлы сохранятся.")},
        confirmButton={TextButton(onClick={
            clear=false
            if(authorized() && !pruning) {
                val stamp=System.currentTimeMillis()+1
                pruning=true
                scope.launch {
                    try {
                        val count=prune(stamp)
                        cleanupMessage="Удалено завершённых очередей и записей удаления: $count"
                        limit=50;detail=null
                    }catch(c: CancellationException){throw c}
                    catch(_: Exception){cleanupMessage="Очистка прервана. Можно повторить."}
                    finally{pruning=false}
                }
            }
        }){Text("Очистить")}},dismissButton={TextButton(onClick={clear=false}){Text("Отмена")}})
}
@Composable
private fun JournalCard(row:OperationJournalRow,context:Context,authorized:()->Boolean,onOpen:()->Unit) {
                Card(Modifier.fillMaxWidth().clickable(enabled=authorized()){onOpen()}) {
                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Surface(shape=MaterialTheme.shapes.small,color=MaterialTheme.colorScheme.surfaceVariant) {
                            Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) {
                                Icon(when(row.kind){"IMPORT"->Icons.Outlined.FileDownload;"EXPORT"->Icons.Outlined.FileUpload;else->Icons.Outlined.DeleteOutline},null)
                            }
                        }
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(journalKind(row.kind),style=MaterialTheme.typography.labelLarge)
                            Text(row.name,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(Formatter.formatFileSize(context,row.bytes.coerceAtLeast(0))+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(row.startedAt)),
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val failedRow=row.state in setOf("FAILED","UNKNOWN","REVIEW_REQUIRED") || row.error!=null
                        Icon(if(failedRow)Icons.Outlined.ErrorOutline else if(row.unfinished)Icons.Outlined.Schedule else Icons.Outlined.CheckCircle,
                            journalState(row.state),tint=if(failedRow)MaterialTheme.colorScheme.error else if(row.unfinished)MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF77B98A))
                    }
                }
}
private fun journalKind(kind: String)=when(kind){"IMPORT"->"Импорт";"EXPORT"->"Экспорт";else->"Удаление"}
private fun journalState(state: String)=when(state) {
    "COMPLETED","DONE"->"Завершено";"COPIED"->"Скопировано";"MOVED"->"Перемещено"
    "SOURCE_RETAINED"->"Исходник сохранён";"SKIPPED"->"Пропущено";"FAILED"->"Ошибка"
    "REVIEW_REQUIRED","UNKNOWN"->"Требуется проверка";"PENDING"->"Ожидает завершения"
    "QUEUED"->"В очереди";"COPYING"->"Запись";"VERIFIED"->"Проверено";else->state
}
