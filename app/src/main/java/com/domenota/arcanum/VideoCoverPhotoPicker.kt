package com.domenota.arcanum

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.domenota.arcanum.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Only photos already in the authenticated local media library. */
@Composable
internal fun VideoCoverPhotoPicker(
    catalog: CatalogDatabase,
    photos: PrivatePhotos,
    authorized: () -> Boolean,
    onClose: () -> Unit,
    onChoose: (Bitmap) -> Unit,
) {
    if (!authorized()) return
    var term by remember { mutableStateOf("") }
    var loadingCover by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val items = remember(catalog, term) {
        val query = LibraryQuery(kind = LibraryKind.IMAGE, text = term).build()
        Pager(PagingConfig(40, prefetchDistance = 8, enablePlaceholders = false, maxSize = 120)) {
            catalog.mediaDao().libraryPages(query)
        }.flow
    }.collectAsLazyPagingItems()
    ProtectedFullscreenWindow(onDismissRequest = onClose, fullEditor = true) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                Text("Фото для обложки", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedTextField(term, { term = it.take(120) }, singleLine = true,
                label = { Text("Поиск фото") }, modifier = Modifier.fillMaxWidth())
            if (loadingCover) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error) ErrorNotice("Не удалось открыть фото")
            if (items.itemCount == 0 && items.loadState.refresh !is androidx.paging.LoadState.Loading) {
                Text("Фото не найдены")
            }
            LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(items.itemCount, key = items.itemKey { it.id }) { index ->
                    val item = items[index] ?: return@items
                    Card(onClick = {
                        if (!loadingCover && authorized()) {
                            loadingCover = true
                            error = false
                            scope.launch {
                                try {
                                    val image = photos.thumbnail(item, 1024)
                                    requireCatalogAccess(authorized)
                                    onChoose(image)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    error = true
                                } catch (_: OutOfMemoryError) {
                                    error = true
                                } finally {
                                    loadingCover = false
                                }
                            }
                        }
                    }, enabled = !loadingCover) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1.4f)) {
                            PrivateMediaThumbnail(item, photos, ContentScale.Crop) {}
                        }
                        Text(item.title, Modifier.padding(6.dp), maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
