package com.domenota.arcanum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Label
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun OrganizationScreen(catalog: CatalogDatabase, tags: Boolean, authorized: () -> Boolean,
                                modifier: Modifier = Modifier) {
    var selected by remember(tags) { mutableStateOf<OrganizationGroup?>(null) }
    var term by remember(tags) { mutableStateOf("") }
    var rows by remember(tags) { mutableStateOf(emptyList<OrganizationGroup>()) }
    var loading by remember(tags) { mutableStateOf(true) }
    var failed by remember(tags) { mutableStateOf(false) }
    LaunchedEffect(tags, term, catalog) {
        loading = true
        failed = false
        try {
            delay(180)
            if (!authorized()) throw ImportAccessDenied()
            val dao = catalog.organizationDao()
            val normalized = Normalizer.normalize(term.trim(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val flow = if (tags) dao.tags(normalized) else dao.categories(term.trim())
            flow.collect { if (!authorized()) throw ImportAccessDenied(); rows = it; loading = false }
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { failed = true; loading = false }
    }
    val group = selected
    if (group != null) {
        BackHandler { selected = null }
        Column(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                Text(group.name, style = MaterialTheme.typography.titleMedium)
            }
            LibraryBrowser(catalog, LibraryScope.ALL, authorized, Modifier.weight(1f),
                categoryId = if (tags) null else group.id, tagId = if (tags) group.id else null)
        }
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(term, { term = it.take(120) }, label = { Text("Поиск") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (failed) Text("Не удалось загрузить справочник", color = MaterialTheme.colorScheme.error)
        else if (rows.isEmpty()) Text(if (term.isNotBlank()) "Ничего не найдено"
            else if (tags) "Назначьте материалу теги в его сведениях." else "Назначьте материалу категорию в его сведениях.")
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(rows, key = { it.id }) { row ->
                Card(onClick = { if (authorized()) selected = row }) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (tags) Icons.Default.Label else Icons.Default.Folder, null)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(row.name)
                            Text(pluralStringResource(R.plurals.material_count, row.count, row.count),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (rows.size == 200) item { Text("Уточните поиск для остальных записей.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun MetadataEditor(item: MediaEntity, catalog: CatalogDatabase, authorized: () -> Boolean,
                            onClose: () -> Unit, onSaved: (MediaEntity) -> Unit,
                            field: ViewerMetadataField = ViewerMetadataField.ALL) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var description by remember(item.id) { mutableStateOf(item.description) }
    var category by remember(item.id) { mutableStateOf("") }
    var tags by remember(item.id) { mutableStateOf("") }
    var ready by remember(item.id) { mutableStateOf(false) }
    var saving by remember(item.id) { mutableStateOf(false) }
    var failure by remember(item.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(item.id, catalog) {
        try {
            if (!authorized()) throw ImportAccessDenied()
            val current = catalog.mediaDao().find(item.id) ?: error("Missing material")
            val metadata = catalog.organizationDao().materialMetadata(current)
            if (!authorized()) throw ImportAccessDenied()
            title = current.title; description = current.description
            category = metadata.category; tags = metadata.tags.joinToString("\n")
            if (metadata.tags.size > 100) failure = "Слишком много тегов для этой формы"
            else ready = true
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) { failure = "Не удалось прочитать сведения" }
    }
    val names = tags.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    AlertDialog(onDismissRequest = { if (!saving) onClose() }, title = { Text(when (field) {
        ViewerMetadataField.ALL -> "Изменить сведения"
        ViewerMetadataField.CATEGORY -> "Категория"
        ViewerMetadataField.NOTES -> "Заметки"
        ViewerMetadataField.TAGS -> "Теги"
    }) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ready && failure == null) CircularProgressIndicator()
                if (field == ViewerMetadataField.ALL) OutlinedTextField(title, { title = it.take(250) }, label = { Text("Название") },
                    singleLine = true, enabled = ready && !saving, modifier = Modifier.fillMaxWidth())
                if (field == ViewerMetadataField.ALL || field == ViewerMetadataField.NOTES) OutlinedTextField(description, { description = it.take(8000) }, label = { Text("Описание") },
                    minLines = 2, maxLines = 5, enabled = ready && !saving, modifier = Modifier.fillMaxWidth())
                if (field == ViewerMetadataField.ALL || field == ViewerMetadataField.CATEGORY) OutlinedTextField(category, { category = it.take(120) }, label = { Text("Категория") },
                    singleLine = true, enabled = ready && !saving, modifier = Modifier.fillMaxWidth())
                if (field == ViewerMetadataField.ALL || field == ViewerMetadataField.TAGS) OutlinedTextField(tags, { tags = it.take(12100) }, label = { Text("Теги, каждый с новой строки") },
                    minLines = 2, maxLines = 5, enabled = ready && !saving, modifier = Modifier.fillMaxWidth())
                Text("Название файла и его содержимое не меняются. Новые категории и теги создаются при сохранении.",
                    style = MaterialTheme.typography.bodySmall)
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = ready && !saving && title.isNotBlank() && names.size <= 100 &&
                names.all { it.length <= 120 }, onClick = {
                if (!authorized()) return@TextButton
                saving = true
                scope.launch {
                    try {
                        catalog.organizationDao().saveMetadata(item.id, title, description, category, names, authorized)
                        if (!authorized()) throw ImportAccessDenied()
                        val changed = catalog.mediaDao().find(item.id) ?: error("Missing material")
                        if (!authorized()) throw ImportAccessDenied()
                        onSaved(changed)
                    } catch (c: CancellationException) { throw c }
                    catch (_: Exception) { failure = "Не удалось сохранить сведения" }
                    finally { saving = false }
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onClose) { Text("Отмена") } })
}
