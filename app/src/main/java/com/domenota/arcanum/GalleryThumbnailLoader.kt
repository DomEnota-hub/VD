package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Session-local bounded cache. No original-sized bitmap decode or disk cache.
 * API26–28 deliberately use the type placeholder until a tested legacy loader exists.
 */
internal class GalleryThumbnailLoader(context: Context, private val isAuthorized: () -> Boolean) {
    private val resolver = context.applicationContext.contentResolver
    private val permits = Semaphore(3)
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    suspend fun load(source: ImportSource, measuredPixels:Int=192): Bitmap? {
        val side=galleryThumbnailBucket(measuredPixels)
        val key="${source.uri}|${source.size}|${source.name}|$side"
        if (Build.VERSION.SDK_INT < 29 || !isAuthorized()) return null
        return permits.withPermit {
            currentCoroutineContext().ensureActive()
            if (!isAuthorized()) return@withPermit null
            cache.get(key)?.let { return@withPermit it }
            val bitmap = try {
                withContext(Dispatchers.IO) {
                    if (!isAuthorized()) null
                    else {
                        val signal=android.os.CancellationSignal()
                        val job=currentCoroutineContext()[kotlinx.coroutines.Job]
                        // Do not wait for a thumbnail before allowing import. Provider failure remains a placeholder.
                        if(job?.isActive==false)null else resolver.loadThumbnail(Uri.parse(source.uri), Size(side, side), signal)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            currentCoroutineContext().ensureActive()
            if (!isAuthorized()) return@withPermit null
            if (bitmap != null) cache.put(key, bitmap)
            bitmap
        }
    }

    fun clear() = cache.evictAll()
}

internal fun galleryThumbnailBucket(pixels:Int):Int = listOf(192,320,384,512,640).firstOrNull{it>=pixels} ?: 640
