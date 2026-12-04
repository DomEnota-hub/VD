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

