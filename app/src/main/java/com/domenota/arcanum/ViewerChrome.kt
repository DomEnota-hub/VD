package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
                color = Color.White, fontWeight = FontWeight.Medium, fontSize = 17.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(date.format(DateTimeFormatter.ofPattern("HH:mm")), color = Color(0xFFAAAAAA), fontSize = 12.sp)
        }
        actions()
    }
}

@Composable
internal fun ViewerFooter(item: MediaEntity, onInfo: () -> Unit, onFavorite: (() -> Unit)?,
                          onTrash: (() -> Unit)?, onMetadata: (() -> Unit)?,
                          modifier: Modifier = Modifier,
                          onMenuVisibility: (Boolean) -> Unit = {},
                          additional: @Composable ColumnScope.(close: () -> Unit) -> Unit = { _ -> }) {
    var menu by remember(item.id) { mutableStateOf(false) }
    fun dismiss() { menu = false; onMenuVisibility(false) }
    Row(modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onInfo) { Icon(Icons.Rounded.Info, "Сведения", tint = Color.White) }
        if (onFavorite != null) IconButton(onFavorite) {
            Icon(if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (item.favorite) "Убрать из избранного" else "В избранное",
                tint = if (item.favorite) viewerFavoriteColor else Color.White)
        }
        if (onTrash != null) IconButton(onTrash) {
            Icon(Icons.Rounded.DeleteOutline, "В корзину", tint = viewerTrashColor)
        }
        Box {
            IconButton({ menu = true; onMenuVisibility(true) }) { Icon(Icons.Rounded.MoreHoriz, "Ещё", tint = Color.White) }
            MaterialTheme(colorScheme = darkColorScheme(surface = Color(0xFF2C2C2C),
                surfaceContainer = Color(0xFF2C2C2C), onSurface = Color.White,
                onSurfaceVariant = Color(0xFFEEEEEE), primary = Color.White)) {
                DropdownMenu(expanded = menu, onDismissRequest = ::dismiss,
                    modifier = Modifier.widthIn(min = 240.dp, max = 310.dp)) {
                    ViewerMenuItem("Сведения", Icons.Rounded.Info) { dismiss(); onInfo() }
                    if (onMetadata != null) ViewerMenuItem("Изменить сведения", Icons.Rounded.Label) {
                        dismiss(); onMetadata()
                    }
                    additional(::dismiss)
                }
            }
        }
    }
}

@Composable
internal fun ViewerMenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label, color = Color.White) }, onClick = onClick,
        leadingIcon = { Icon(icon, null, tint = Color.White) })
}
