package com.domenota.arcanum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ReplaceMaterialUrlsDialog(
    dao: MaterialLinkDao,
    kind: String,
    collectionId: String?,
    collectionName: String?,
    authorized: () -> Boolean,
    onChanged: () -> Unit,
    onClose: () -> Unit,
) {
    var mode by remember { mutableStateOf(UrlReplacementMode.HOST) }
    var host by remember { mutableStateOf("") }
    var oldPath by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<MaterialUrlChange>?>(null) }
    var applied by remember { mutableStateOf<List<MaterialUrlChange>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val rule = MaterialUrlReplacement(host.trim(), oldPath, replacement.trim(), mode)
    val label = when (kind) { "IMAGE" -> "Фото"; "VIDEO" -> "Видео"; "PDF" -> "PDF"; else -> "Все типы" }

    fun invalidate() {
        preview = null
        error = null
    }
    fun runAction(block: suspend () -> Unit) {
        if (busy || !authorized()) return
        focus.clearFocus()
        keyboard?.hide()
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = when (failure.message) {
                    "LINK_SCOPE_TOO_LARGE" -> "Выберите меньшую область, например отдельную подборку."
                    "LINK_REPLACEMENT_DUPLICATE" -> "Замена создаст одинаковые адреса. Изменения не сохранены."
                    "LINK_PREVIEW_STALE" -> "Ссылки изменились. Операция отменена целиком."
                    else -> "Не удалось выполнить операцию со ссылками."
                }
                if (applied == null) preview = null
            } finally {
                busy = false
            }
        }
    }
    val changes = applied
    AssignmentDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Заменить часть ссылок") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${collectionName ?: "Вся библиотека"} · $label · назначенные ссылки")
                if (changes == null) {
                    DialogActions {
                        FilterChip(mode == UrlReplacementMode.HOST, {
                            mode = UrlReplacementMode.HOST
                            replacement = ""
                            invalidate()
                        }, { Text("Домен") }, enabled = !busy)
                        FilterChip(mode == UrlReplacementMode.PATH_PREFIX, {
                            mode = UrlReplacementMode.PATH_PREFIX
                            replacement = ""
                            invalidate()
                        }, { Text("Начало пути") }, enabled = !busy)
                    }
                    val uriKeyboard = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    OutlinedTextField(host, { host = it.take(253); invalidate() },
                        label = { Text("Текущий домен") }, singleLine = true, enabled = !busy,
                        keyboardOptions = uriKeyboard, modifier = Modifier.fillMaxWidth())
                    if (mode == UrlReplacementMode.PATH_PREFIX) {
                        OutlinedTextField(oldPath, { oldPath = it.take(2048); invalidate() },
                            label = { Text("Текущее начало пути") }, singleLine = true, enabled = !busy,
                            keyboardOptions = uriKeyboard, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(replacement, { replacement = it.take(2048); invalidate() },
                        label = { Text(if (mode == UrlReplacementMode.HOST) "Новый домен" else "Новое начало пути") },
                        singleLine = true, enabled = !busy, keyboardOptions = uriKeyboard,
                        modifier = Modifier.fillMaxWidth())
                    preview?.let { rows ->
                        Text("Совпадений: ${rows.size}")
                        rows.take(3).forEach { row -> Text("${row.before}\n→ ${row.after}") }
                    }
                } else {
                    Text("Заменено ссылок: ${changes.size}. Отмена доступна, пока открыто это окно.")
                }
                error?.let { ErrorNotice(it) }
            }
        },
        confirmButton = {
            val rows = preview
            when {
                changes != null -> PrimaryAction(enabled = !busy, onClick = onClose) { Text("Готово") }
                rows == null -> PrimaryAction(enabled = !busy && rule.isValid(), onClick = {
                    runAction {
                        val candidates = dao.candidates(kind, collectionId, authorized)
                        preview = withContext(Dispatchers.Default) {
                            candidates.mapNotNull { row ->
                                val before = row.url ?: return@mapNotNull null
                                val after = rule.replace(before) ?: return@mapNotNull null
                                MaterialUrlChange(row.id, before, after)
                            }
                        }
                        requireCatalogAccess(authorized)
                    }
                }) { Text("Предпросмотр") }
                else -> PrimaryAction(enabled = !busy && rows.isNotEmpty(), onClick = {
                    runAction {
                        dao.replaceExisting(rows, rule, collectionId, kind, authorized)
                        applied = rows
                        onChanged()
                    }
                }) { Text("Заменить · ${rows.size}") }
            }
        },
        dismissButton = {
            if (changes == null) SecondaryAction(enabled = !busy, onClick = onClose) { Text("Отмена") }
            else SecondaryAction(enabled = !busy, onClick = {
                runAction {
                    dao.undoReplacement(changes, authorized)
                    onChanged()
                    onClose()
                }
            }) { Text("Отменить замену") }
        },
    )
}
