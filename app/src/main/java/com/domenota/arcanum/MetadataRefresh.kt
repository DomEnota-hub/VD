package com.domenota.arcanum

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*

/** Serialized, bounded read-only metadata work; resumes from persisted checkpoints. */
internal suspend fun refreshCatalogMetadata(context: Context,catalog: CatalogDatabase,authorized: ()->Boolean)=withContext(Dispatchers.IO) {
    val dao=catalog.metadataDao()
    while(authorized()) {
        currentCoroutineContext().ensureActive()
        val row=dao.next()
        if(row==null){delay(3000);continue}
        val result=try {
            requireCatalogAccess(authorized)
            val file=ownedViewerFile(context,row,row.kind)
            when(row.kind) {
                "IMAGE" -> {
                    val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true}
                    BitmapFactory.decodeFile(file.path,bounds)
                    check(bounds.outWidth>0 && bounds.outHeight>0)
                    val rotated=runCatching {ExifInterface(file).rotationDegrees%180!=0}.getOrDefault(false)
                    FileMetadata(if(rotated)bounds.outHeight else bounds.outWidth,if(rotated)bounds.outWidth else bounds.outHeight)
                }
                "VIDEO" -> {
                    val retriever=MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.path)
                        fun value(key: Int)=retriever.extractMetadata(key)?.toIntOrNull()?.takeIf {it>0}
                        val width=value(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        val height=value(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        val duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf {it>0}
                        val rotated=(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0)%180!=0
                        check(width!=null && height!=null && duration!=null)
                        FileMetadata(if(rotated)height else width,if(rotated)width else height,duration)
                    }finally {retriever.release()}
                }
                "PDF" -> {
                    val descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
                    val count=try {PdfRenderer(descriptor).use {it.pageCount}}catch(error: Throwable){runCatching {descriptor.close()};throw error}
                    check(count>0);FileMetadata(pageCount=count)
                }
                else -> error("UNKNOWN_KIND")
            }
        }catch(c: CancellationException){throw c}
        catch(_: Exception){null}
        catch(_: OutOfMemoryError){null}
        requireCatalogAccess(authorized)
        dao.finish(row,result,System.currentTimeMillis(),authorized)
        delay(100)
    }
}
@Composable internal fun MetadataOptions(catalog: CatalogDatabase,authorized: ()->Boolean) {
    val flow=remember(catalog){catalog.metadataDao().failedCount()}
    val failed: Int? by flow.collectAsState(initial=null)
    val scope=rememberCoroutineScope()
    var message by remember {mutableStateOf<String?>(null)}
    var retrying by remember {mutableStateOf(false)}
    val count=failed
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                if(count==null)Text("Загрузка…",color=MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    Icon(if(count==0)Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,null,
                        modifier=Modifier.size(48.dp),tint=if(count==0)Color(0xFF77B98A) else MaterialTheme.colorScheme.error)
                    Text(if(count==0)"Ошибок нет" else "Ошибки: $count",style=MaterialTheme.typography.headlineSmall)
                    if(count>0)Button(enabled=!retrying && authorized(),onClick={
                        retrying=true
                        scope.launch {
                            try {
                                requireCatalogAccess(authorized)
                                catalog.metadataDao().retryFailures()
                                requireCatalogAccess(authorized)
                                message="Повтор поставлен в очередь"
                            }catch(c:CancellationException){throw c}
                            catch(_:Exception){message="Не удалось повторить"}
                            finally{retrying=false}
                        }
                    }){Icon(Icons.Outlined.Refresh,null);Spacer(Modifier.width(8.dp));Text("Повторить")}
                }
                message?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
            }
        }
    }
}
