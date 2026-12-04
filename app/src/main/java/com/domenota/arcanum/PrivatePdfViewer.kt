package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Native, seekable, read-only PDF. One page at a time; no whole-document bitmap/cache/copy. */
internal class PrivatePdf(context: Context, private val authorized: () -> Boolean) {
    private val app = context.applicationContext
    private suspend fun access() {
        currentCoroutineContext().ensureActive()
        if (!authorized()) throw ImportAccessDenied()
    }
    private suspend fun <T> read(item: MediaEntity, block: (PdfRenderer) -> T): T =
        withContext(Dispatchers.IO) {
            slots.withPermit {
                access()
                val file = ownedViewerFile(app, item, "PDF")
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try { PdfRenderer(descriptor) }
                catch (e: Throwable) { descriptor.close(); throw e }
                renderer.use { document -> access(); block(document) }
            }
        }
    suspend fun count(item: MediaEntity): Int {
        val n = read(item) { it.pageCount }
        access()
        return n
    }
    suspend fun page(item: MediaEntity, index: Int, maxSide: Int = 1536): Bitmap {
        val image = read(item) { document ->
            require(index in 0 until document.pageCount)
            document.openPage(index).use { page ->
                // Render at native aspect ratio, bounded even for extreme drawings.
                val (width, height) = viewerRenderSize(page.width, page.height, maxSide)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } catch (e: Throwable) { bitmap.recycle(); throw e }
            }
        }
        try { access(); return image }
        catch (e: Throwable) { image.recycle(); throw e }
    }
    companion object { private val slots = Semaphore(2) }
}

@Composable
internal fun PrivatePdfViewer(item: MediaEntity, authorized: () -> Boolean,
                              onClose: () -> Unit, onInfo: () -> Unit) {
    val context = LocalContext.current
    val pdf = remember(item.id) { PrivatePdf(context, authorized) }
    var revision by remember(item.id) { mutableIntStateOf(0) }
    var count by remember(item.id, revision) { mutableIntStateOf(0) }
    var failed by remember(item.id, revision) { mutableStateOf(false) }
    LaunchedEffect(item.id, revision) {
        try { count = pdf.count(item); if (count <= 0) failed = true }
        catch (c: CancellationException) { throw c }
        catch (_: Exception) { failed = true }
    }
    val list = rememberLazyListState()
    val visiblePage by remember(list) { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false,
        securePolicy = SecureFlagPolicy.Inherit)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack,
                    stringResource(R.string.photo_back)) }
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 2)
                    if (count > 0) Text(stringResource(R.string.pdf_page_count,
                        visiblePage.coerceAtMost(count), count),
                        style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onInfo) { Icon(Icons.Default.Info, stringResource(R.string.photo_info)) }
            }
            when {
                failed -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.pdf_open_failed), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { revision++ }) { Text(stringResource(R.string.import_retry)) }
                    }
                }
                count == 0 -> Text(stringResource(R.string.loading))
                else -> LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(count, key = { it }) { index ->
                        PdfPageSurface(item, pdf, index)
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageSurface(item: MediaEntity, pdf: PrivatePdf, index: Int) {
    var image by remember(item.id, index) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(item.id, index) { mutableStateOf(false) }
    var retry by remember(item.id, index) { mutableIntStateOf(0) }
    LaunchedEffect(item.id, index, retry) {
        failed = false
        try { image = pdf.page(item, index) }
        catch (c: CancellationException) { throw c }
        catch (_: Exception) { failed = true }
        catch (_: OutOfMemoryError) { failed = true }
    }
    val bitmap = image
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), stringResource(R.string.pdf_page_label, index + 1),
            Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height).padding(horizontal = 4.dp),
            contentScale = ContentScale.Fit)
    } else Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
        if (failed) TextButton(onClick = { retry++ }) { Text(stringResource(R.string.import_retry)) }
        else Text(stringResource(R.string.pdf_page_label, index + 1))
    }
}
