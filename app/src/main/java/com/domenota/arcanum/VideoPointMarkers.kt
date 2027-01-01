package com.domenota.arcanum

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun VideoMarkerButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        BadgedBox(badge = { Badge { Text(if (count > 99) "99+" else count.toString()) } }) {
            OutlinedVideoControlIcon(Icons.Outlined.BookmarkBorder, "Временные метки", Modifier.size(23.dp))
        }
    }
}

@Composable
internal fun VideoMarkerPanel(
    item: MediaEntity,
    markers: List<VideoMarkerEntity>,
    catalog: CatalogDatabase,
    currentTime: Long,
    readCurrentTime: () -> Long,
    authorized: () -> Boolean,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!authorized()) return
    val scope = rememberCoroutineScope()
    var editing by remember(item.id) { mutableStateOf<VideoMarkerEntity?>(null) }
    var name by remember(item.id) { mutableStateOf("") }
    var removing by remember(item.id) { mutableStateOf<VideoMarkerEntity?>(null) }
    var busy by remember(item.id) { mutableStateOf(false) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    val duration = item.durationMs?.takeIf { it > 0 }
    val draft = editing

    fun change(failure: String, block: suspend () -> Unit) {
        if (busy || !authorized()) return
        busy = true
        error = null
        scope.launch {
            try {
                requireCatalogAccess(authorized)
                block()
                requireCatalogAccess(authorized)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    Surface(modifier.testTag("video_marker_panel"), color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large, tonalElevation = 3.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Временные метки", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть метки") }
            }
            error?.let { ErrorNotice(it) }
            if (draft != null) {
                Text(galleryVideoClock(draft.startMs), style = MaterialTheme.typography.labelMedium)
                OutlinedTextField(name, { name = it.take(250) }, singleLine = true, enabled = !busy,
                    label = { Text("Название по желанию") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                DialogActions {
                    SecondaryAction(enabled = !busy, onClick = { editing = null }) { Text("Отмена") }
                    PrimaryAction(enabled = !busy, onClick = {
                        change("Не удалось сохранить метку") {
                            val dao = catalog.annotationDao()
                            val existing = dao.marker(draft.id)
                            val latest = if (draft.name.isEmpty()) {
                                check(existing == null)
                                draft
                            } else {
                                check(existing?.mediaId == item.id)
                                requireNotNull(existing)
                            }
                            val label = catalogName(name).ifBlank { galleryVideoClock(latest.startMs) }
                            dao.saveMarker(latest.copy(name = label), authorized)
                            editing = null
                        }
                    }) { Text("Сохранить") }
                }
            } else {
                TextButton(
                    enabled = duration != null && !busy,
                    onClick = {
                        if (authorized() && duration != null) {
                            val point = readCurrentTime().coerceIn(0, duration)
                            name = ""
                            editing = VideoMarkerEntity(UUID.randomUUID().toString(), item.id, "", point,
                                createdAt = System.currentTimeMillis())
                        }
                    },
                ) { Text("＋ Добавить метку · " + galleryVideoClock(currentTime)) }
                if (markers.isEmpty()) Text("Меток пока нет", Modifier.padding(start = 8.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().testTag("video_marker_list")) {
                    items(markers, key = { it.id }) { point ->
                        VideoMarkerRow(point, enabled = !busy, onSeek = {
                            if (authorized()) onSeek(point.startMs)
                        }, onEdit = {
                            if (authorized()) {
                                editing = point
                                name = point.name.takeUnless { it == galleryVideoClock(point.startMs) }.orEmpty()
                            }
                        }, onRemove = { if (authorized()) removing = point })
                    }
                }
            }
        }
    }

    removing?.let { point ->
        ArcanumAlertDialog(onDismissRequest = { if (!busy) removing = null },
            title = { Text("Удалить метку?") },
            text = { Text(galleryVideoClock(point.startMs)) },
            destructive = true,
            dismissButton = { SecondaryAction(enabled = !busy, onClick = { removing = null }) { Text("Отмена") } },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    change("Не удалось удалить метку") {
                        catalog.annotationDao().removeAnnotation("VIDEO", point.id, item.id, authorized)
                        removing = null
                    }
                }) { Text("Удалить") }
            })
    }
}

@Composable
private fun VideoMarkerRow(point: VideoMarkerEntity, enabled: Boolean,
                           onSeek: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    var options by remember(point.id) { mutableStateOf(false) }
    val time = galleryVideoClock(point.startMs)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).testTag("video_marker_seek_${point.startMs}")
            .clickable(enabled = enabled, onClick = onSeek).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            if (point.name.isNotBlank() && point.name != time) Text(point.name,
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
        Box {
            IconButton(enabled = enabled, onClick = { options = true }) { Icon(Icons.Outlined.MoreVert, "Действия метки") }
            ArcanumMenu(options, { options = false }) {
                ArcanumMenuAction("Изменить метку", { options = false; onEdit() }, { Icon(Icons.Outlined.Edit, null) })
                ArcanumMenuAction("Удалить метку", { options = false; onRemove() }, { Icon(Icons.Outlined.DeleteOutline, null) })
            }
        }
    }
}
