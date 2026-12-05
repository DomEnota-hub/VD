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
    var rows by remember(journal) { mutableStateOf(emptyList<DiagnosticEntry>()) }
    var extended by remember(journal) { mutableStateOf(journal.extended) }
    var errors by remember { mutableStateOf(false) }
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
                    journal.snapshot()
                }
                if (!authorized()) break
                rows = snapshot.takeLast(250).asReversed()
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
                Switch(extended, onCheckedChange = { value ->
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
        if (dropped > 0) Text("Пропущено записей: $dropped", color = MaterialTheme.colorScheme.error)
        if (failed) Text("Журнал недоступен", color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(rows.filter { !errors || it.event.level != DiagnosticLevel.INFO }) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.area.name + " · " + SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date(row.time)),
                            style = MaterialTheme.typography.labelSmall)
                        Text(row.event.name, color = when (row.event.level) {
                            DiagnosticLevel.ERROR -> MaterialTheme.colorScheme.error
                            DiagnosticLevel.WARNING -> MaterialTheme.colorScheme.primary
                            DiagnosticLevel.INFO -> MaterialTheme.colorScheme.onSurface
                        })
                        if (row.value != null) Text(listOfNotNull(row.value, row.total).joinToString(" / "),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if(export && onExport!=null)AlertDialog(onDismissRequest={export=false},title={Text("Экспорт диагностики")},
        text={Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("Отчёт содержит диагностические события, версию и модель устройства. Выберите место сохранения.")
            OutlinedButton(onClick={export=false;if(authorized())onExport(DiagnosticFormat.MARKDOWN)},
                modifier=Modifier.fillMaxWidth()){Text("Markdown (.md)")}
            OutlinedButton(onClick={export=false;if(authorized())onExport(DiagnosticFormat.JSON)},
                modifier=Modifier.fillMaxWidth()){Text("JSON (.json)")}
        }},confirmButton={TextButton(onClick={export=false}){Text("Отмена")}})
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("Очистить диагностику?") },
        text = { Text("Журнал операций и материалы сохранятся.") },
        confirmButton = { TextButton(onClick = {
            clear = false
            if (authorized()) scope.launch {
                try { withContext(Dispatchers.IO) { journal.clear() }; if (authorized()) rows = emptyList() }
                catch (c: CancellationException) { throw c }
                catch (_: Exception) { failed = true }
            }
        }) { Text("Очистить") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Отмена") } })
}
