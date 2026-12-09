package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Session-local bounded cache. No original-sized bitmap decode or disk cache.
 * Provider thumbnail first; bounded sampled local URI fallback. API26 video remains a placeholder.
 */
internal class GalleryThumbnailLoader(context: Context, private val isAuthorized: () -> Boolean) {
    private val appContext=context.applicationContext
    private val resolver = appContext.contentResolver
    private val permits = Semaphore(3)
    private val requestLocks = ThumbnailRequestLocks()
    private val cacheEpoch = java.util.concurrent.atomic.AtomicLong()
    private data class CacheKey(val source:ImportSource,val side:Int)
    private val cache = object : LruCache<CacheKey, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: CacheKey, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun load(source: ImportSource, measuredPixels:Int=192): Bitmap? {
        val side=galleryThumbnailBucket(measuredPixels)
        val key=CacheKey(source,side)
        if (!isAuthorized()) return null
        val epoch = cacheEpoch.get()
        fun valid() = isAuthorized() && cacheEpoch.get() == epoch
        cache.get(key)?.let { if (valid()) return it }
        return requestLocks.forKey(key.toString()).withLock {
            currentCoroutineContext().ensureActive()
            if (!valid()) return@withLock null
            cache.get(key)?.let { return@withLock it }
            permits.withPermit {
            currentCoroutineContext().ensureActive()
            if (!valid()) return@withPermit null
            cache.get(key)?.let { return@withPermit it }
            val bitmap = try {
                withContext(Dispatchers.IO) {
                    if (!valid()) null
                    else {
                        // Propagate cancellation to the provider when a row leaves composition or import starts.
                        val uri=Uri.parse(source.uri)
                        val primary=if(Build.VERSION.SDK_INT>=29)providerThumbnail(uri,side) else null
                        currentCoroutineContext().ensureActive()
                        if(primary!=null)primary else if(valid())localFallback(uri,source.kind,side)else null
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            currentCoroutineContext().ensureActive()
            synchronized(cache) {
                if (!valid()) return@withPermit null
                if (bitmap != null) cache.put(key, bitmap)
            }
            bitmap
            }
        }
    }

    @androidx.annotation.RequiresApi(29)
    private suspend fun providerThumbnail(uri:Uri,side:Int):Bitmap? = suspendCancellableCoroutine { continuation ->
        val signal=android.os.CancellationSignal()
        continuation.invokeOnCancellation { runCatching { signal.cancel() } }
        if(continuation.isActive){
            try {
                continuation.resume(resolver.loadThumbnail(uri,Size(side,side),signal))
            } catch(c:CancellationException) {
                continuation.cancel(c)
            } catch(_:Exception) {
                continuation.resume(null)
            }
        }
    }

    private fun localFallback(uri:Uri,kind:SourceKind,side:Int):Bitmap?{
        if(uri.scheme!="content" || !isAuthorized())return null
        return when(kind){
            SourceKind.VIDEO->{
                val retriever=MediaMetadataRetriever()
                try{
                    try{retriever.setDataSource(appContext,uri)}
                    catch(_:Exception){
                        resolver.openAssetFileDescriptor(uri,"r")?.use{fd->
                            if(fd.declaredLength>=0)retriever.setDataSource(fd.fileDescriptor,fd.startOffset,fd.declaredLength)
                            else retriever.setDataSource(fd.fileDescriptor)
                        } ?: return null
                    }
                    val duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val at=(duration/3L).coerceIn(0L,Long.MAX_VALUE/1000L)*1000L
                    if(!isAuthorized())null
                    else if(Build.VERSION.SDK_INT>=27){
                        retriever.getScaledFrameAtTime(at,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,side,side)
                            ?: retriever.getScaledFrameAtTime(0L,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,side,side)
                    }
                    else null
                }finally{retriever.release()}
            }
            SourceKind.IMAGE->{
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                resolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
                if(bounds.outWidth<=0 || bounds.outHeight<=0 || !isAuthorized())return null
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>side*2 && sample<(1 shl 28))sample*=2
                val options=BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.RGB_565}
                resolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,options)}
            }
            else->null
        }
    }

    fun clear() { synchronized(cache) { cacheEpoch.incrementAndGet(); cache.evictAll() } }
}

internal fun galleryThumbnailBucket(pixels:Int):Int = listOf(192,320,384,512,640).firstOrNull{it>=pixels} ?: 640
