package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.ActorTagCount
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.LibraryKind
import com.domenota.arcanum.database.MAX_ACTOR_TAGS
import com.domenota.arcanum.database.MatchMode
import com.domenota.arcanum.database.actorTagCounts
import com.domenota.arcanum.database.requireCatalogAccess
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActorTagFilter(
    catalog: CatalogDatabase,
    personId: String,
    links: String,
    kind: LibraryKind,
    active: Set<String>,
    activeMatch: MatchMode,
    authorized: () -> Boolean,
    onDismiss: () -> Unit,
    onApply: (Set<String>, MatchMode) -> Unit,
) {
    if (!authorized()) return
    var draft by remember(personId, active) { mutableStateOf(active) }
    var match by remember(personId, activeMatch) { mutableStateOf(activeMatch) }
    var term by remember(personId) { mutableStateOf("") }
    var rows by remember(personId, links, kind) { mutableStateOf<List<ActorTagCount>?>(null) }
    var failed by remember(personId, links, kind) { mutableStateOf(false) }
    LaunchedEffect(catalog, personId, links, kind) {
        try {
            requireCatalogAccess(authorized)
            catalog.mediaDao().observeActorTagCounts(actorTagCounts(personId, links, kind)).collect {
                requireCatalogAccess(authorized)
                rows = it
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            failed = true
        }
    }

    AssignmentDialog(
        onDismissRequest = onDismiss,
        title = { Text("Теги актёра") },
        expanded = true,
        text = {
            Column(Modifier.fillMaxSize()) {
                val available = rows
                val availableIds = remember(available) { available?.mapTo(hashSetOf()) { it.id } }
                val unavailable = availableIds?.let { ids -> draft.count { it !in ids } } ?: 0
                val matches = remember(available, term) {
                    available?.filter { it.name.contains(term.trim(), ignoreCase = true) }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(match == MatchMode.ALL, { match = MatchMode.ALL }, label = { Text("Все выбранные") },
                        enabled = authorized())
                    FilterChip(match == MatchMode.ANY, { match = MatchMode.ANY }, label = { Text("Любой выбранный") },
                        enabled = authorized())
                    TextButton(onClick = { draft = emptySet(); match = MatchMode.ALL },
                        enabled = (draft.isNotEmpty() || match != MatchMode.ALL) && authorized()) {
                        Text("Сбросить")
                    }
                }
                if (unavailable > 0) {
                    Text("В текущей выборке недоступно тегов: $unavailable", style = MaterialTheme.typography.bodySmall)
                }
                if (draft.size >= MAX_ACTOR_TAGS) {
                    Text("Выбрано максимально доступное число тегов", style = MaterialTheme.typography.bodySmall)
                }
                if (!available.isNullOrEmpty()) {
                    AssignmentSearchField(term, { term = it.take(120) }, "TAG", authorized())
                }
                when {
                    failed -> ErrorNotice("Не удалось загрузить теги актёра")
                    matches == null -> Text("Загрузка…")
                    matches.isEmpty() -> Text(if (term.isBlank()) "У материалов нет тегов" else "Ничего не найдено")
                    else -> LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("actor_tag_list")) {
                        items(matches, key = { it.id }) { row ->
                            val checked = row.id in draft
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("actor_tag_${row.id}")
                                    .toggleable(checked, enabled = authorized() && (checked || draft.size < MAX_ACTOR_TAGS),
                                        role = Role.Checkbox, onValueChange = { value ->
                                            if (authorized()) draft = if (value) draft + row.id else draft - row.id
                                        }),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Checkbox(checked, onCheckedChange = null)
                                Text(row.name, Modifier.weight(1f))
                                Text(pluralStringResource(R.plurals.material_count, row.count, row.count),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { PrimaryAction(enabled = authorized(), onClick = { if (authorized()) onApply(draft, match) }) { Text("Применить") } },
        dismissButton = { SecondaryAction(onClick = onDismiss) { Text("Отмена") } },
    )
}
