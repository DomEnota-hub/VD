package com.domenota.arcanum

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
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
import java.text.DateFormat
import java.util.Date

private const val HISTORY_WINDOW=30L*24*60*60*1000
@Composable
internal fun OperationJournal(catalog: CatalogDatabase,authorized: ()->Boolean,onImport: ((String)->Unit)?,
    onExportBatch: ((String)->Unit)?,onExport: ((List<String>)->Unit)?,modifier: Modifier=Modifier) {
    val context=LocalContext.current
    val prefs=remember(context){context.getSharedPreferences("operation_history",Context.MODE_PRIVATE)}
    var hiddenBefore by remember {mutableLongStateOf(prefs.getLong("hidden_before",0L))}
    var now by remember {mutableLongStateOf(System.currentTimeMillis())}
    var kind by remember {mutableStateOf("ALL")}
    var errors by remember {mutableStateOf(false)}
    var offset by remember {mutableIntStateOf(0)}
    var rows by remember {mutableStateOf(emptyList<OperationJournalRow>())}
    var ready by remember {mutableStateOf(false)}
    var failed by remember {mutableStateOf(false)}
    var clear by remember {mutableStateOf(false)}
    var detail by remember {mutableStateOf<OperationJournalRow?>(null)}
    LaunchedEffect(Unit){while(authorized()){now=System.currentTimeMillis();delay(60_000)}}
    val since=maxOf(hiddenBefore,(now-HISTORY_WINDOW).coerceAtLeast(0))
    LaunchedEffect(catalog,since,kind,errors,offset) {
        try {
            ready=false;failed=false
            catalog.operationJournalDao().observe(since,kind,errors,50,offset).collect {
                requireCatalogAccess(authorized);rows=it;ready=true
            }
        }catch(c: CancellationException){throw c}
        catch(_: Exception){failed=true}
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row {
            FilterChip(kind=="ALL",{kind="ALL";offset=0},{Text("Все")})
            FilterChip(kind=="IMPORT",{kind="IMPORT";offset=0},{Text("Импорт")})
            FilterChip(kind=="EXPORT",{kind="EXPORT";offset=0},{Text("Экспорт")})
        }
        Row {
            FilterChip(kind=="REMOVAL",{kind="REMOVAL";offset=0},{Text("Удаление")})
            FilterChip(errors,{errors=!errors;offset=0},{Text("Ошибки")})
            TextButton(onClick={clear=true}){Text("Очистить")}
        }
        if(onExport!=null)TextButton(onClick={if(authorized())onExport(emptyList())}){Text("Очереди экспорта")}
        if(!ready && !failed)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(failed)Text("Не удалось загрузить журнал",color=MaterialTheme.colorScheme.error)
        else if(ready && rows.isEmpty())Text("Нет операций по выбранным условиям")
        LazyColumn(Modifier.weight(1f)) {
            if(ready)items(rows,key={it.kind+":"+it.id}) {row->
                ListItem(headlineContent={Text(row.name,maxLines=2)},
                    supportingContent={Text(journalKind(row.kind)+" · "+journalState(row.state)+" · "+Formatter.formatFileSize(context,row.bytes.coerceAtLeast(0)))},
                    trailingContent={TextButton(onClick={if(authorized())detail=row}){Text("Детали")}})
                HorizontalDivider()
            }
        }
        Row {
            TextButton(enabled=ready && offset>0,onClick={offset=(offset-50).coerceAtLeast(0)}){Text("Назад")}
            TextButton(enabled=ready && rows.size==50,onClick={offset+=50}){Text("Далее")}
        }
        Text("Завершённые операции за 30 дней. Незавершённые остаются до разрешения.",style=MaterialTheme.typography.bodySmall)
    }
    detail?.let {row->
        AlertDialog(onDismissRequest={detail=null},title={Text(journalKind(row.kind))},text={Column {
            Text(row.name)
            Text("Начало: "+DateFormat.getDateTimeInstance().format(Date(row.startedAt)))
            Text("Статус: "+journalState(row.state))
            Text("Размер: "+Formatter.formatFileSize(context,row.bytes.coerceAtLeast(0)))
            row.error?.let {Text("Код: $it")}
            if(row.kind=="REMOVAL" && row.unfinished)Text("Повтор доступен в корзине для оставшегося материала.")
        }},confirmButton={TextButton(onClick={
            if(authorized()){
                val batch=row.batchId
                if(batch!=null)when(row.kind){"IMPORT"->onImport?.invoke(batch);"EXPORT"->onExportBatch?.invoke(batch)}
                detail=null
            }
        }){Text(if(row.batchId!=null)"Открыть операцию" else "Закрыть")}},dismissButton={TextButton(onClick={detail=null}){Text("Назад")}})
    }
    if(clear)AlertDialog(onDismissRequest={clear=false},title={Text("Очистить видимую историю?")},
        text={Text("Завершённые записи будут скрыты. Незавершённые операции и данные, необходимые для восстановления файлов, останутся.")},
        confirmButton={TextButton(onClick={
            if(authorized()) {
                val stamp=System.currentTimeMillis()
                if(prefs.edit().putLong("hidden_before",stamp).commit()){hiddenBefore=stamp;offset=0;detail=null}
            };clear=false
        }){Text("Очистить")}},dismissButton={TextButton(onClick={clear=false}){Text("Отмена")}})
}
private fun journalKind(kind: String)=when(kind){"IMPORT"->"Импорт";"EXPORT"->"Экспорт";else->"Удаление"}
private fun journalState(state: String)=when(state) {
    "COMPLETED","DONE"->"Завершено";"COPIED"->"Скопировано";"MOVED"->"Перемещено"
    "SOURCE_RETAINED"->"Исходник сохранён";"SKIPPED"->"Пропущено";"FAILED"->"Ошибка"
    "REVIEW_REQUIRED","UNKNOWN"->"Требуется проверка";"PENDING"->"Ожидает завершения"
    "QUEUED"->"В очереди";"COPYING"->"Запись";"VERIFIED"->"Проверено";else->state
}
