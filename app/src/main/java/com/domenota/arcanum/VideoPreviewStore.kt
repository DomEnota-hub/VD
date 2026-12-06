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
private const val MAX_PREVIEW_BYTES=16L*1024*1024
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
    private fun entries(context:Context):List<File> =
        videoDerivedDirectory(context,true,false).listFiles()?.filter{it.name.matches(Regex("[0-9a-f]{64}-[0-9a-f]{64}\\.mp4")) && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}.orEmpty()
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
    suspend fun prepare(context:Context,catalog:CatalogDatabase,item:MediaEntity,authorized:()->Boolean):File=worker.withLock {
        requireCatalogAccess(authorized)
        check(TransferCoordinator.consumer.tryLock()){"TRANSFER_BUSY"}
        try {
            val current=withContext(Dispatchers.IO){requireCatalogAccess(authorized);requireNotNull(catalog.mediaDao().find(item.id))}
            check(current.trashedAt==null && videoIdentity(current)==videoIdentity(item))
            val source=withContext(Dispatchers.IO){ownedViewerFile(context,current,"VIDEO")}
            val root=withContext(Dispatchers.IO){videoDerivedDirectory(context,true).also{dir->
                dir.listFiles()?.filter{it.name.startsWith("preview-") && it.name.endsWith(".part.mp4") && Files.isRegularFile(it.toPath(),NOFOLLOW_LINKS)}?.forEach{it.delete()}
            }}
            val oldPlan=current.previewPlan
            val storedDuration=oldPlan?.split('|',limit=4)?.getOrNull(2)?.toLongOrNull()?.takeIf{it>0}
            if(storedDuration!=null && decodeVideoPlan(current,storedDuration,oldPlan)!=null){
                val cached=File(root,"${videoDigest(current.id)}-${videoDigest(requireNotNull(oldPlan))}.mp4")
                if(withContext(Dispatchers.IO){Files.isRegularFile(cached.toPath(),NOFOLLOW_LINKS) && cached.length() in 1..MAX_PREVIEW_BYTES}){
                    requireCatalogAccess(authorized);withContext(Dispatchers.IO){cached.setLastModified(System.currentTimeMillis())};return@withLock cached
                }
            }
            val metadata=withContext(Dispatchers.IO){probe(source)}
            val existing=decodeVideoPlan(current,metadata.duration,current.previewPlan)
            val intervals=existing ?: sampleVideoIntervals(metadata.duration)
            val encoded=encodeVideoPlan(current,metadata.duration,intervals)
            if(existing==null)catalog.withTransaction {
                requireCatalogAccess(authorized)
                check(catalog.mediaDao().updateVideoPreviewPlan(current.id,requireNotNull(current.sha256),current.sizeBytes,current.previewPlan,encoded)==1)
                requireCatalogAccess(authorized)
            }
            val file=File(root,"${videoDigest(current.id)}-${videoDigest(encoded)}.mp4")
            if(withContext(Dispatchers.IO){Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1..MAX_PREVIEW_BYTES}) {
                requireCatalogAccess(authorized)
                withContext(Dispatchers.IO){file.setLastModified(System.currentTimeMillis())}
                return@withLock file
            }
            check(context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true){"POWER_SAVER"}
            check(root.usableSpace>32L*1024*1024){"PREVIEW_STORAGE_LOW"}
            val temp=withContext(Dispatchers.IO){File.createTempFile("preview-", ".part.mp4",root).also{check(it.delete())}}
            try {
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
                withContext(Dispatchers.IO){
                    requireCatalogAccess(authorized)
                    check(Files.isRegularFile(temp.toPath(),NOFOLLOW_LINKS) && temp.length() in 1..MAX_PREVIEW_BYTES)
                    val result=probe(temp)
                    check(!result.audio && maxOf(result.width,result.height)<=640 && kotlin.math.abs(result.duration-intervals.sumOf{it.lengthMs})<=1000L)
                    val latest=requireNotNull(catalog.mediaDao().find(current.id))
                    check(latest.trashedAt==null && videoIdentity(latest)==videoIdentity(current) && latest.previewPlan==encoded)
                    requireCatalogAccess(authorized)
                    check(temp.renameTo(file));file.setLastModified(System.currentTimeMillis());prune(context,file)
                }
                file
            }finally{withContext(NonCancellable+Dispatchers.IO){temp.delete()}}
        }finally{TransferCoordinator.consumer.unlock()}
    }
}
