package com.domenota.arcanum

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import androidx.room.withTransaction
import com.domenota.arcanum.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

private const val PREVIEW_CACHE_LIMIT=128L*1024*1024
internal const val MAX_PREVIEW_BYTES=16L*1024*1024
private const val PREVIEW_SPACE_RESERVE=32L*1024*1024
// Stable diagnostic stage numbers; never log source paths or exception messages.
internal enum class VideoPreviewStage(val code:Long) {
    ACCESS(1),TRANSFER(2),SOURCE(3),CACHE(4),PROBE(5),PLAN(6),POWER(7),SPACE(8),TEMP(9),ENCODE(10),VERIFY(11),PUBLISH(12)
}
internal class VideoPreviewPreparationFailure(val stage:VideoPreviewStage,cause:Exception):Exception(cause)
private data class VideoProbe(val duration:Long,val width:Int,val height:Int,val audio:Boolean)
private fun probe(file:File):VideoProbe {
    val retriever=MediaMetadataRetriever()
    try {
        FileInputStream(file).use{retriever.setDataSource(it.fd)}
        val duration=requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull())
        var w=requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull())
        var h=requireNotNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull())
        if(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in setOf(90,270)){val swap=w;w=h;h=swap}
        require(duration>0 && w>0 && h>0)
        return VideoProbe(duration,w,h,retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes")
    }finally{retriever.release()}
}
@OptIn(UnstableApi::class)
internal object VideoPreviewStore {
    private val worker=Mutex()
    private fun entries(context:Context,prepared:Boolean=false):List<File> =
        (if(prepared)preparedPreviewDirectory(context,false) else videoDerivedDirectory(context,true,false)).listFiles()?.filter{it.name.matches(Regex("[0-9a-f]{64}-[0-9a-f]{64}\\.mp4")) && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}.orEmpty()
    private fun prune(context:Context,keep:File?) {
        val files=entries(context).sortedBy{it.lastModified()}
        var total=files.sumOf{it.length()}
        for(file in files){if(total<=PREVIEW_CACHE_LIMIT)break;if(file==keep)continue;val length=file.length();if(file.delete())total-=length}
        check(total<=PREVIEW_CACHE_LIMIT)
    }
    suspend fun bytes(context:Context,authorized:()->Boolean):Long=withContext(Dispatchers.IO){worker.withLock{requireCatalogAccess(authorized);entries(context).sumOf{it.length()}}}
    suspend fun clear(context:Context,authorized:()->Boolean):Long=withContext(Dispatchers.IO){worker.withLock{
        var bytes=0L
        entries(context).forEach{requireCatalogAccess(authorized);val length=it.length();if(it.delete())bytes+=length}
        bytes
    }}
    suspend fun preparedBytes(context:Context,authorized:()->Boolean):Long=withContext(Dispatchers.IO){worker.withLock{
        requireCatalogAccess(authorized);entries(context,true).sumOf{it.length()}
    }}
    suspend fun clearPrepared(context:Context,authorized:()->Boolean):Long=withContext(Dispatchers.IO){worker.withLock{
        requireCatalogAccess(authorized)
        var bytes=0L
        entries(context,true).forEach{requireCatalogAccess(authorized);val length=it.length();if(it.delete())bytes+=length}
        bytes
    }}
    private fun valid(file:File)=Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..MAX_PREVIEW_BYTES
    private fun nameFor(item:MediaEntity,plan:String)="${videoDigest(item.id)}-${videoDigest(plan)}.mp4"
    private fun knownName(item:MediaEntity):String? {
        val plan=item.previewPlan ?: return null
        val duration=plan.split('|',limit=4).getOrNull(2)?.toLongOrNull()?.takeIf{it>0} ?: return null
        return if(decodeVideoPlan(item,duration,plan)!=null)nameFor(item,plan)else null
    }
    suspend fun prepared(context:Context,item:MediaEntity,authorized:()->Boolean):Boolean=withContext(Dispatchers.IO){worker.withLock{
        requireCatalogAccess(authorized)
        knownName(item)?.let{valid(File(preparedPreviewDirectory(context,false),it))} ?: false
    }}
    // Keep persistent previews separate from the bounded LRU. A same-filesystem
    // rename promotes an existing verified cache entry without transcoding.
    private fun promote(cached:File,target:File,authorized:()->Boolean):File {
        requireCatalogAccess(authorized)
        if(valid(target))return target
        check(valid(cached))
        check(cached.renameTo(target))
        return target
    }
    suspend fun prepare(context:Context,catalog:CatalogDatabase,item:MediaEntity,authorized:()->Boolean,persistent:Boolean=false):File=worker.withLock {
        val journal=(context.applicationContext as? ArcanumApplication)?.diagnostics
        val started=android.os.SystemClock.elapsedRealtime()
        var stage=VideoPreviewStage.ACCESS
        var transferLocked=false
        journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_STARTED)
        try {
            requireCatalogAccess(authorized)
            stage=VideoPreviewStage.TRANSFER
            check(TransferCoordinator.consumer.tryLock()){"TRANSFER_BUSY"}
            transferLocked=true
            stage=VideoPreviewStage.SOURCE
            val current=withContext(Dispatchers.IO){requireCatalogAccess(authorized);requireNotNull(catalog.mediaDao().find(item.id))}
            check(current.trashedAt==null && videoIdentity(current)==videoIdentity(item))
            val source=withContext(Dispatchers.IO){ownedViewerFile(context,current,"VIDEO")}
            stage=VideoPreviewStage.CACHE
            val root=withContext(Dispatchers.IO){(if(persistent)preparedPreviewDirectory(context) else videoDerivedDirectory(context,true)).also{dir->
                dir.listFiles()?.filter{it.name.startsWith("preview-") && it.name.endsWith(".part.mp4") && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}?.forEach{it.delete()}
            }}
            val oldPlan=current.previewPlan
            val storedDuration=oldPlan?.split('|',limit=4)?.getOrNull(2)?.toLongOrNull()?.takeIf{it>0}
            if(storedDuration!=null && decodeVideoPlan(current,storedDuration,oldPlan)!=null){
                val name=nameFor(current,requireNotNull(oldPlan))
                val cached=withContext(Dispatchers.IO){
                    val durable=File(preparedPreviewDirectory(context,false),name)
                    val temporary=File(videoDerivedDirectory(context,true,false),name)
                    when {
                        valid(durable)->durable
                        persistent && valid(temporary)->promote(temporary,File(root,name),authorized)
                        else->File(root,name)
                    }
                }
                if(withContext(Dispatchers.IO){valid(cached)}){
                    requireCatalogAccess(authorized);withContext(Dispatchers.IO){cached.setLastModified(System.currentTimeMillis())};journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_READY,value=1,durationMs=android.os.SystemClock.elapsedRealtime()-started);return@withLock cached
                }
            }
            stage=VideoPreviewStage.PROBE
            val metadata=withContext(Dispatchers.IO){probe(source)}
            stage=VideoPreviewStage.PLAN
            val existing=decodeVideoPlan(current,metadata.duration,current.previewPlan)
            val intervals=existing ?: sampleVideoIntervals(metadata.duration)
            val encoded=encodeVideoPlan(current,metadata.duration,intervals)
            if(existing==null)catalog.withTransaction {
                requireCatalogAccess(authorized)
                check(catalog.mediaDao().updateVideoPreviewPlan(current.id,requireNotNull(current.sha256),current.sizeBytes,current.previewPlan,encoded)==1)
                requireCatalogAccess(authorized)
            }
            val file=File(root,nameFor(current,encoded))
            if(withContext(Dispatchers.IO){Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..MAX_PREVIEW_BYTES}) {
                requireCatalogAccess(authorized)
                withContext(Dispatchers.IO){file.setLastModified(System.currentTimeMillis())}
                journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_READY,value=1,durationMs=android.os.SystemClock.elapsedRealtime()-started)
                return@withLock file
            }
            stage=VideoPreviewStage.POWER
            check(context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true){"POWER_SAVER"}
            stage=VideoPreviewStage.SPACE
            check(withContext(Dispatchers.IO){root.usableSpace}>PREVIEW_SPACE_RESERVE+(if(persistent)MAX_PREVIEW_BYTES else 0L)){"PREVIEW_STORAGE_LOW"}
            stage=VideoPreviewStage.TEMP
            val temp=withContext(Dispatchers.IO){File.createTempFile("preview-", ".part.mp4",root).also{check(it.delete())}}
            try {
                stage=VideoPreviewStage.ENCODE
                val (width,height)=viewerRenderSize(metadata.width,metadata.height,640)
                val w=(width/2*2).coerceAtLeast(2);val h=(height/2*2).coerceAtLeast(2)
                val edited=intervals.map{part->
                    val media=MediaItem.Builder().setUri(Uri.fromFile(source)).setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder().setStartPositionMs(part.startMs).setEndPositionMs(part.startMs+part.lengthMs).build()).build()
                    EditedMediaItem.Builder(media).setRemoveAudio(true).setEffects(Effects(emptyList(),listOf(
                        Presentation.createForWidthAndHeight(w,h,Presentation.LAYOUT_SCALE_TO_FIT),
                        FrameDropEffect.createDefaultFrameDropEffect(24f)))).build()
                }
                val composition=Composition.Builder(EditedMediaItemSequence.withVideoFrom(edited)).build()
                withContext(Dispatchers.Main.immediate){
                    val done=CompletableDeferred<Unit>()
                    val transformer=Transformer.Builder(context.applicationContext).setVideoMimeType(MimeTypes.VIDEO_H264)
                        .setUsePlatformDiagnostics(false).addListener(object:Transformer.Listener{
                            override fun onCompleted(composition:Composition,exportResult:ExportResult){done.complete(Unit)}
                            override fun onError(composition:Composition,exportResult:ExportResult,exportException:ExportException){done.completeExceptionally(exportException)}
                        }).build()
                    try {
                        requireCatalogAccess(authorized);transformer.start(composition,temp.absolutePath)
                        withTimeout(90000L){while(!done.isCompleted){requireCatalogAccess(authorized);delay(100)};done.await()}
                    }finally{transformer.cancel()}
                }
                stage=VideoPreviewStage.VERIFY
                withContext(Dispatchers.IO){
                    requireCatalogAccess(authorized)
                    check(Files.isRegularFile(temp.toPath(),NOFOLLOW_LINKS) && temp.length() in 1..MAX_PREVIEW_BYTES)
                    val result=probe(temp)
                    check(!result.audio && maxOf(result.width,result.height)<=640 && kotlin.math.abs(result.duration-intervals.sumOf{it.lengthMs})<=1000L)
                    val latest=requireNotNull(catalog.mediaDao().find(current.id))
                    check(latest.trashedAt==null && videoIdentity(latest)==videoIdentity(current) && latest.previewPlan==encoded)
                    requireCatalogAccess(authorized)
                    stage=VideoPreviewStage.PUBLISH
                    check(!persistent || root.usableSpace>PREVIEW_SPACE_RESERVE)
                    check(temp.renameTo(file));file.setLastModified(System.currentTimeMillis())
                    if(!persistent)prune(context,file)
                    else entries(context,true).filter{it!=file && it.name.startsWith(videoDigest(current.id)+"-")}.forEach{requireCatalogAccess(authorized);it.delete()}
                }
                journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_READY,value=0,durationMs=android.os.SystemClock.elapsedRealtime()-started)
                file
            }finally{withContext(NonCancellable+Dispatchers.IO){temp.delete()}}
        }catch(e:TimeoutCancellationException){
            journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_FAILED,value=stage.code,total=-1,durationMs=android.os.SystemClock.elapsedRealtime()-started);throw e
        }catch(e:CancellationException){
            journal?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_PREVIEW_CANCELLED,value=stage.code);throw e
        }catch(e:Exception){
            journal?.record(DiagnosticArea.VIEWER,if(stage==VideoPreviewStage.POWER)DiagnosticEvent.VIDEO_PREVIEW_DEFERRED else DiagnosticEvent.VIDEO_PREVIEW_FAILED,
                value=stage.code,total=(e as? ExportException)?.errorCode?.toLong(),durationMs=android.os.SystemClock.elapsedRealtime()-started);throw VideoPreviewPreparationFailure(stage,e)
        }finally{if(transferLocked)TransferCoordinator.consumer.unlock()}
    }
}
