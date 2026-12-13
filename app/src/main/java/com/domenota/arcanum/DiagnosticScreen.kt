package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DiagnosticScreen(journal: DiagnosticJournal, authorized: () -> Boolean,
    onExport: ((DiagnosticFormat)->Unit)? = null) {
    var crashDetails by remember(journal){mutableStateOf<String?>(null)}
    var rows by remember(journal) { mutableStateOf(emptyList<DiagnosticEntry>()) }
    var extended by remember(journal) { mutableStateOf(journal.extended) }
    var errors by remember { mutableStateOf(false) }
    var area by remember {mutableStateOf<DiagnosticArea?>(null)}
    var selectedVersion by remember {mutableStateOf("ALL")}
    var operation by remember {mutableStateOf<java.util.UUID?>(null)}
    var limit by remember {mutableIntStateOf(100)}
    var clear by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var dropped by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(journal) {
        while (authorized()) {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    if (!authorized()) throw ImportAccessDenied()
                    journal.snapshot() to journal.crashDetails()
                }
                if (!authorized()) break
                rows = snapshot.first.asReversed();crashDetails=snapshot.second
                dropped = journal.droppedCount()
                failed = false
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { failed = true }
            delay(1500)
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Расширенное логирование", Modifier.weight(1f))
                ArcanumSwitch(extended, onCheckedChange = { value ->
                    if (authorized()) scope.launch {
                        try {
                            withContext(Dispatchers.IO) { journal.setExtended(value) }
                            if (authorized()) extended = value
                        } catch (c: CancellationException) { throw c }
                        catch (_: Exception) { failed = true }
                    }
                }, enabled = authorized())
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(errors, { errors = !errors }, { Text("Важное") })
            Spacer(Modifier.weight(1f))
            if(onExport!=null)TextButton(onClick={if(authorized())export=true}){Text("Экспорт")}
            TextButton(onClick = { if (authorized()) clear = true }) { Text("Очистить") }
        }
        SettingsChoiceRow("Подсистема",area?.name ?: "ALL",listOf("ALL" to "Все")+DiagnosticArea.entries.map{it.name to diagnosticAreaLabel(it)},authorized()) { value ->
            area=DiagnosticArea.entries.firstOrNull{it.name==value};limit=100
        }
        val versions=remember(rows){rows.mapNotNull{it.version}.distinct().sortedByDescending{it.code}}
        LaunchedEffect(versions){if(selectedVersion !in setOf("ALL","UNKNOWN") && versions.none{it.key()==selectedVersion})selectedVersion="ALL"}
        SettingsChoiceRow("Версия",selectedVersion,listOf("ALL" to "Все","UNKNOWN" to "Неизвестна")+
            versions.map{it.key() to "${it.name} (${it.code}) · ${it.commit.take(7)}"},authorized()){selectedVersion=it;limit=100}
        if(operation!=null)TextButton(onClick={operation=null;limit=100}) {Text("Сбросить фильтр операции")}
        val filtered=rows.filter {(!errors || it.event.level!=DiagnosticLevel.INFO) && (area==null || it.area==area) && (operation==null || it.operation==operation) &&
            (selectedVersion=="ALL" || (selectedVersion=="UNKNOWN" && it.version==null) || it.version?.key()==selectedVersion)}
        if (dropped > 0) ErrorNotice("Пропущено записей: $dropped")
        if (failed) ErrorNotice("Журнал недоступен")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if(!crashDetails.isNullOrBlank())item { var expanded by remember {mutableStateOf(false)}; Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Скрыть отчёт о сбое" else "Последний сбой",color=MaterialTheme.colorScheme.error)}; if(expanded)Text(crashDetails.orEmpty(),style=MaterialTheme.typography.bodySmall) } } }
            items(filtered.take(limit)) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.area.name + " · " + SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(row.time)),
                            style = MaterialTheme.typography.labelSmall)
                        Text(row.version?.let{"${it.name} (${it.code})"} ?: "Версия неизвестна",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(row.event.name, color = when (row.event.level) {
                            DiagnosticLevel.ERROR -> MaterialTheme.colorScheme.error
                            DiagnosticLevel.WARNING -> MaterialTheme.colorScheme.primary
                            DiagnosticLevel.INFO -> MaterialTheme.colorScheme.onSurface
                        })
                        row.operation?.let { id -> TextButton(onClick={operation=id;limit=100}) {Text("Операция "+id.toString().take(8))} }
                        row.durationMs?.let {Text("$it мс",style=MaterialTheme.typography.bodySmall)}
                        if (row.value != null) Text(listOfNotNull(row.value, row.total).joinToString(" / "),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(filtered.size>limit)item {TextButton(onClick={limit+=100}){Text("Показать ещё")}}
            if(filtered.isEmpty())item {Text("Нет событий")}
        }
    }
    if(export && onExport!=null)ArcanumAlertDialog(onDismissRequest={export=false},title={Text("Экспорт диагностики")},
        text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("Отчёт содержит все сохранённые события с их версиями и модель устройства. Фильтры экрана не ограничивают экспорт.")
            OutlinedButton(onClick={export=false;if(authorized())onExport(DiagnosticFormat.MARKDOWN)},
                modifier=Modifier.fillMaxWidth()){Text("Markdown (.md)")}
            OutlinedButton(onClick={export=false;if(authorized())onExport(DiagnosticFormat.JSON)},
                modifier=Modifier.fillMaxWidth()){Text("JSON (.json)")}
        }},confirmButton={SecondaryAction(onClick={export=false}){Text("Отмена")}})
    if (clear) ArcanumAlertDialog(destructive=true,onDismissRequest = { clear = false }, title = { Text("Очистить диагностику?") },
        text = { Text("Журнал операций и материалы сохранятся.") },
        confirmButton = { PrimaryAction(destructive=true,onClick = {
            clear = false
            if (authorized()) scope.launch {
                try { withContext(Dispatchers.IO) { journal.clear() }; if (authorized()) { rows = emptyList(); crashDetails=null } }
                catch (c: CancellationException) { throw c }
                catch (_: Exception) { failed = true }
            }
        }) { Text("Очистить") } },
        dismissButton = { SecondaryAction(onClick = { clear = false }) { Text("Отмена") } })
}

private fun diagnosticAreaLabel(area:DiagnosticArea)=when(area) {
    DiagnosticArea.APP->"Приложение"
    DiagnosticArea.IMPORT->"Импорт"
    DiagnosticArea.EXPORT->"Экспорт"
    DiagnosticArea.MOVE->"Перемещение"
    DiagnosticArea.PERMISSION->"Разрешения"
    DiagnosticArea.VIEWER->"Просмотрщики"
    DiagnosticArea.SECURITY->"Защита"
    DiagnosticArea.STORAGE->"Хранилище"
    DiagnosticArea.UI->"Интерфейс"
}
