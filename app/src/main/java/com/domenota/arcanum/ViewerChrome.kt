package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.domenota.arcanum.database.MediaEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Visual donor: ML GalleryMediaViewer (7f72377); private Arcanum actions only.
// White controls, black image surface, red favorite/trash. No editor or external intents.
internal val viewerFavoriteColor = Color(0xFFFF435E)
internal val viewerTrashColor = Color(0xFFE55775)
internal enum class ViewerMetadataField { ALL, CATEGORY, TAGS, COLLECTIONS, PEOPLE }

@Composable
internal fun ViewerHeader(item: MediaEntity, onClose: () -> Unit,
                          modifier: Modifier = Modifier,
                          actions: @Composable RowScope.() -> Unit = {}) {
    val date = remember(item.createdAt, item.addedAt) {
        Instant.ofEpochMilli(item.createdAt ?: item.addedAt).atZone(ZoneId.systemDefault())
    }
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад к медиатеке", tint = Color.White) }
        Column(Modifier.weight(1f).padding(start = 5.dp)) {
            Text(date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru-RU"))),
                color = Color.White, fontWeight = FontWeight.Medium, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(date.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color(0xFFAAAAAA), fontSize = 12.sp)
        }
        actions()
    }
}

/** ML action order, with editor omitted. External publication stays disabled
 * until the dedicated private export flow is implemented; no URI grants here.
 */
@Composable
internal fun ViewerFooter(item: MediaEntity, onInfo: () -> Unit, onFavorite: (() -> Unit)?,
                          onTrash: (() -> Unit)?, onMetadata: ((ViewerMetadataField) -> Unit)?,
                          modifier: Modifier = Modifier,
                          onMenuVisibility: (Boolean) -> Unit = {},
                          onShare: (() -> Unit)? = null,
                          additional: @Composable ColumnScope.(close: () -> Unit) -> Unit = { _ -> }) {
    var menu by remember(item.id) { mutableStateOf(false) }
    fun dismiss() { menu = false; onMenuVisibility(false) }
    Row(modifier.fillMaxWidth().height(68.dp).padding(horizontal = 10.dp)
        .testTag("viewer_action_bar"),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShare?.invoke() }, enabled = onShare != null) {
            Icon(Icons.Rounded.IosShare, "Поделиться через проверенный экспорт копии",
                modifier = Modifier.size(26.dp), tint = if(onShare==null)Color.White.copy(alpha = .38f) else Color.White)
        }
        IconButton(onClick = { onFavorite?.invoke() }, enabled = onFavorite != null) {
            Icon(if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (item.favorite) "Убрать из избранного" else "В избранное",
                modifier = Modifier.size(28.dp),
                tint = if (onFavorite == null) Color.Gray else if (item.favorite) viewerFavoriteColor else Color.White)
        }
        IconButton(onClick = { onTrash?.invoke() }, enabled = onTrash != null) {
            Icon(Icons.Rounded.DeleteOutline, "В корзину", modifier = Modifier.size(26.dp),
                tint = if (onTrash == null) Color.Gray else viewerTrashColor)
        }
        Box {
            IconButton({ menu = true; onMenuVisibility(true) }) {
                Icon(Icons.Rounded.MoreHoriz, "Ещё", modifier = Modifier.size(28.dp), tint = Color.White)
            }
            MaterialTheme(colorScheme = darkColorScheme(surface = Color(0xFF2C2C2C),
                surfaceContainer = Color(0xFF2C2C2C), onSurface = Color.White,
                onSurfaceVariant = Color(0xFFEEEEEE), primary = Color.White),
                shapes = MaterialTheme.shapes.copy(extraSmall = RoundedCornerShape(16.dp))) {
                DropdownMenu(expanded = menu, onDismissRequest = ::dismiss,
                    modifier = Modifier.widthIn(min = 260.dp, max = 300.dp).heightIn(max = 490.dp)) {
                    if (onMetadata != null) ViewerMenuItem("В категорию", Icons.Rounded.FolderOpen) {
                        dismiss(); onMetadata(ViewerMetadataField.CATEGORY)
                    }
                    ViewerMenuItem("Карточка материала", Icons.Rounded.Info) { dismiss(); onInfo() }
                    if (onMetadata != null) {
                        ViewerMenuItem("Теги", Icons.Rounded.Label) { dismiss(); onMetadata(ViewerMetadataField.TAGS) }
                        ViewerMenuItem("Коллекции", Icons.Rounded.CollectionsBookmark) { dismiss(); onMetadata(ViewerMetadataField.COLLECTIONS) }
                        ViewerMenuItem("Люди", Icons.Rounded.People) { dismiss(); onMetadata(ViewerMetadataField.PEOPLE) }
                        ViewerMenuItem("Организация материала", Icons.Rounded.DriveFileRenameOutline) {
                            dismiss(); onMetadata(ViewerMetadataField.ALL)
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color(0xFF555555))
                    additional(::dismiss)
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Color(0xFF555555))
                    if(onShare!=null) ViewerMenuItem("Экспорт копии для передачи", Icons.Rounded.ContentCopy) {dismiss();onShare()}
                    if(onShare!=null) ViewerMenuItem("Открыть экспортированную копию", Icons.Rounded.OpenInNew) {dismiss();onShare()}
                    Text("Внешние действия требуют явного экспорта копии. Исходник не удаляется.",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 11.sp, color = Color(0xFFAAAAAA))
                }
            }
        }
    }
}

@Composable
internal fun ViewerMenuItem(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    val tint = if (enabled) Color.White else Color(0xFF777777)
    DropdownMenuItem(text = { Text(label, color = tint, fontSize = 14.sp,
        fontWeight = FontWeight.Medium) }, onClick = onClick, enabled = enabled,
        modifier = Modifier.heightIn(min = 52.dp),
        leadingIcon = { Icon(icon, null, modifier = Modifier.size(22.dp), tint = tint) })
}
