package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import com.domenota.arcanum.database.MediaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

internal data class PhotoDetail(val bitmap: Bitmap,val rect: RectF)

internal data class DecodedPhoto(val bitmap: Bitmap, val sourceWidth: Int, val sourceHeight: Int)

/** ML decodeSampledUri/scaleThumbnail pattern, restricted to owned files and bounded work. */
internal class PrivatePhotos(context: Context, private val isAuthorized: () -> Boolean) {
    private val app = context.applicationContext
    private val diagnostics get()=(app as? ArcanumApplication)?.diagnostics
    private val thumbnailRequests = ThumbnailRequestLocks()
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val prefetched = object : LruCache<String,DecodedPhoto>(24 * 1024 * 1024) {
        override fun sizeOf(key: String,value: DecodedPhoto)=value.bitmap.allocationByteCount
    }
    fun canView(): Boolean=isAuthorized()
    private suspend fun requireAccess() {
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
    }
    private fun source(media: MediaEntity): File = ownedViewerFile(app, media, media.kind)

    private suspend fun decodeThumbnail(media: MediaEntity, file: File, maxSide: Int): Bitmap = when (media.kind) {
        "IMAGE" -> try {
            decode(file, maxSide * 2).bitmap
        } catch (c: kotlinx.coroutines.CancellationException) { throw c }
        catch (_: Exception) {
            requireAccess()
            // Some platform image decoders fail at a particular sample size.
            // Use the same bounded path as the working full viewer, then downscale.
            decode(file, 2048).bitmap
        }
        "VIDEO" -> VideoPresentationStore.read(app,media,maxSide)
            ?: media.coverTimeMs?.let{time->videoThumbnail(file,time,maxSide)}
            ?: automaticVideoThumbnail(file,media.durationMs,maxSide,media.id.hashCode())
        "PDF" -> {
            val spec=PdfCoverSpec.decode(media.pdfCoverSpec)
            val pdf=PrivatePdf(app,isAuthorized)
            val frame=pdf.page(media,spec?.page ?: 0,if(spec!=null)minOf(1536,maxSide*2) else maxSide)
            val crop=spec?.crop ?: PdfCrop()
            if(crop==PdfCrop())frame else {
                val x=(frame.width*crop.left).roundToInt().coerceIn(0,frame.width-1)
                val y=(frame.height*crop.top).roundToInt().coerceIn(0,frame.height-1)
                val r=(frame.width*crop.right).roundToInt().coerceIn(x+1,frame.width)
                val b=(frame.height*crop.bottom).roundToInt().coerceIn(y+1,frame.height)
                val result=Bitmap.createBitmap(frame,x,y,r-x,b-y)
                if(result!==frame)frame.recycle()
                result
            }
        }
        else -> throw IllegalArgumentException("Unsupported thumbnail kind")
    }

    private fun <T> withVideoRetriever(file:File,action:(MediaMetadataRetriever)->T):T {
        val retriever=MediaMetadataRetriever()
        try {
            return java.io.FileInputStream(file).use{input->
                retriever.setDataSource(input.fd)
                action(retriever)
            }
        }finally{retriever.release()}
    }

    private suspend fun automaticVideoThumbnail(file:File,durationMs:Long?,maxSide:Int,seed:Int):Bitmap {
        requireAccess()
        var candidate:Bitmap?=null
        val retriever=MediaMetadataRetriever()
        val input=try{java.io.FileInputStream(file)}catch(e:Exception){retriever.release();throw e}
        try {
            retriever.setDataSource(input.fd)
            val duration=durationMs?.takeIf{it>1L} ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            // Stable pseudo-random interior frames, bounded to three attempts.
            for(time in automaticThumbnailTimes(duration,seed)) {
                requireAccess()
                val frame=try {retrieverFrame(retriever,time,maxSide,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)}catch(c:kotlinx.coroutines.CancellationException){throw c}
                    catch(_:Exception){continue}
                if(candidate==null || !almostBlack(frame)) {
                    candidate?.recycle();candidate=frame
                } else frame.recycle()
                requireAccess()
                if(candidate?.let{!almostBlack(it)}==true)break
            }
            return requireNotNull(candidate){"VIDEO_THUMBNAIL_UNAVAILABLE"}.also{candidate=null}
        }finally{candidate?.recycle();try{retriever.release()}finally{input.close()}}
    }
    private fun almostBlack(bitmap:Bitmap):Boolean {
        if(bitmap.config==Bitmap.Config.HARDWARE)return false
        var dark=0
        for(y in 0..7)for(x in 0..7) {
            val pixel=bitmap.getPixel(x*(bitmap.width-1)/7,y*(bitmap.height-1)/7)
            if(android.graphics.Color.red(pixel)<24 && android.graphics.Color.green(pixel)<24 && android.graphics.Color.blue(pixel)<24)dark++
        }
        return dark>=60
    }

    private fun videoThumbnail(file: File,timeMs: Long=0,maxSide: Int=320): Bitmap =
        withVideoRetriever(file){retrieverFrame(it,timeMs,maxSide,MediaMetadataRetriever.OPTION_CLOSEST)}

    private fun retrieverFrame(retriever:MediaMetadataRetriever,timeMs:Long,maxSide:Int,option:Int):Bitmap {
        val width=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val (w,h)=viewerRenderSize(width,height,maxSide)
        val timeUs=Math.multiplyExact(timeMs,1000L)
        val started=android.os.SystemClock.elapsedRealtime()
        for(method in videoFrameAttempts(Build.VERSION.SDK_INT,width,height,option==MediaMetadataRetriever.OPTION_CLOSEST_SYNC)){
            val sync=method==VideoFrameMethod.SCALED_SYNC || method==VideoFrameMethod.FULL_SYNC
            val seek=if(sync)MediaMetadataRetriever.OPTION_CLOSEST_SYNC else option
            val raw=try{
                when(method){
                    VideoFrameMethod.SCALED, VideoFrameMethod.SCALED_SYNC ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1)
                            retriever.getScaledFrameAtTime(timeUs, seek, w, h)
                        else null
                    VideoFrameMethod.FULL,VideoFrameMethod.FULL_SYNC->retriever.getFrameAtTime(timeUs,seek)
                }
            }catch(c:kotlinx.coroutines.CancellationException){throw c}catch(_:Exception){null}
            if(raw==null)continue
            val longest=max(raw.width,raw.height)
            val result=if(longest>maxSide){
                try{Bitmap.createScaledBitmap(raw,(raw.width.toDouble()*maxSide/longest).roundToInt().coerceAtLeast(1),
                    (raw.height.toDouble()*maxSide/longest).roundToInt().coerceAtLeast(1),true)}
                finally{raw.recycle()}
            }else raw
            diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_FRAME_READY,value=method.code,total=maxSide.toLong(),
                durationMs=android.os.SystemClock.elapsedRealtime()-started,verbose=true)
            return result
        }
        throw IllegalStateException("VIDEO_THUMBNAIL_UNAVAILABLE")
    }
    private fun key(media: MediaEntity, maxSide: Int = 0) = MessageDigest.getInstance("SHA-256")
         .digest("media-thumbnail-${if(media.kind=="VIDEO")if(media.coverTimeMs==null)"v6" else "v5" else "v4"}|$maxSide|${media.kind}|${media.id}|${media.storageName}|${media.sha256}|${media.sizeBytes}${if(media.kind=="VIDEO")"|${media.coverRevision}|${media.coverTimeMs}" else if(media.kind=="PDF")"|${media.coverRevision}|${media.pdfCoverSpec}" else ""}".toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun cacheDirectory(): File {
        val root = File(app.cacheDir.canonicalFile, "photo-thumbnails")
        // Two concurrent first thumbnails may both see a missing directory.
        if (!root.isDirectory) root.mkdirs()
        check(root.isDirectory)
        check(root.canonicalFile == root.absoluteFile)
        return root
    }

    suspend fun thumbnail(media: MediaEntity, maxSide: Int = 320): Bitmap = withContext(Dispatchers.IO) {
        require(maxSide in setOf(320, 640, 1024))
        requireAccess()
        val file = source(media) // Validate ownership even on a memory-cache hit.
        val key = key(media,maxSide)
        memory.get(key)?.let { requireAccess(); return@withContext it }
        thumbnailRequests.forKey(key).withLock {
        requireAccess()
        memory.get(key)?.let { requireAccess(); return@withLock it }
        decoding.withPermit {
            requireAccess()
            memory.get(key)?.let { requireAccess(); return@withPermit it }
            val root = try { cacheDirectory() } catch (_: Exception) { null }
            val cached = root?.let { File(it, "$key.jpg") }
            var bitmap: Bitmap? = null
            try {
                if (cached != null) {
                    // A broken or inaccessible derived cache is never a media-read failure.
                    bitmap = try {
                        if (Files.isRegularFile(cached.toPath(), NOFOLLOW_LINKS)) {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(cached.path, bounds)
                            if (bounds.outWidth in 1..maxSide && bounds.outHeight in 1..maxSide)
                                BitmapFactory.decodeFile(cached.path) else null
                        } else null
                    } catch (_: Exception) { null }
                }
                if (bitmap == null) {
                    val start=android.os.SystemClock.elapsedRealtime()
                    bitmap = decodeThumbnail(media, file, maxSide)
                    diagnostics?.record(DiagnosticArea.STORAGE,DiagnosticEvent.THUMBNAIL_READY,value=maxSide.toLong(),
                        durationMs=android.os.SystemClock.elapsedRealtime()-start,verbose=true)
                    val decoded = requireNotNull(bitmap)
                    val longest = max(decoded.width, decoded.height)
                    if (longest > maxSide) {
                        val factor = maxSide.toFloat() / longest
                        bitmap = Bitmap.createScaledBitmap(decoded,
                            (decoded.width * factor).roundToInt().coerceAtLeast(1),
                            (decoded.height * factor).roundToInt().coerceAtLeast(1), true)
                        if (bitmap !== decoded) decoded.recycle()
                    }
                    requireAccess()
                    // Cache is expendable; failures must not prevent viewing or touch originals.
                    if (root != null && cached != null) cacheWrites.withLock {
                        runCatching {
                            val temp = File.createTempFile("photo-", ".tmp", root)
                            try {
                                FileOutputStream(temp).use { check(requireNotNull(bitmap).compress(Bitmap.CompressFormat.JPEG, 88, it)) }
                                requireAccess()
                                if (!temp.renameTo(cached)) temp.delete()
                            } finally { temp.delete() }
                            prune(root)
                        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    }
                }
                requireAccess()
                val ready = requireNotNull(bitmap)
                memory.put(key, ready)
                ready
            } catch (failure: Throwable) {
                bitmap?.recycle()
                if(failure !is kotlinx.coroutines.CancellationException)diagnostics?.record(DiagnosticArea.STORAGE,DiagnosticEvent.THUMBNAIL_FAILED)
                throw failure
            }
        }
        }
    }

    suspend fun photo(media: MediaEntity): DecodedPhoto = withContext(Dispatchers.IO) {
        requireAccess()
        require(media.kind == "IMAGE")
        val file = source(media)
        decoding.withPermit {
            requireAccess()
            val cached=prefetched.remove(key(media))
            val image=if(cached!=null && !cached.bitmap.isRecycled)cached else decode(file,2048)
            try { requireAccess(); image }
            catch (failure: Throwable) { image.bitmap.recycle(); throw failure }
        }
    }

    /** At most two neighbors from the viewer's actual query window; one-use cache.
     * Each result is bounded; a cache hit still revalidates the owned source. */
    suspend fun prefetch(media: MediaEntity)=withContext(Dispatchers.IO) {
        requireAccess();require(media.kind=="IMAGE")
        val file=source(media);val cacheKey=key(media)
        if(prefetched.get(cacheKey)!=null)return@withContext
        decoding.withPermit {
            requireAccess()
            if(prefetched.get(cacheKey)!=null)return@withPermit
            val image=decode(file,2048)
            try {requireAccess();prefetched.put(cacheKey,image)}
            catch(failure: Throwable){image.bitmap.recycle();throw failure}
        }
        Unit
    }

    suspend fun animation(media: MediaEntity): PhotoAnimation=withContext(Dispatchers.IO) {
        requireAccess();require(media.kind=="IMAGE")
        decoding.withPermit {
            requireAccess()
            val result=decodePhotoAnimation(source(media))
            requireAccess()
            result
        }
    }

    /** Decode only the visible original region; preserve EXIF orientation without modifying bytes. */
    suspend fun detail(media: MediaEntity,visible: RectF): PhotoDetail=withContext(Dispatchers.IO) {
        requireAccess();require(media.kind=="IMAGE")
        decoding.withPermit {
            requireAccess();val file=source(media)
            val bounds=BitmapFactory.Options().apply {inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.path,bounds)
            require(bounds.outWidth>0 && bounds.outHeight>0)
            val exif=ExifInterface(file)
            val orientation=Matrix().apply {
                if(exif.isFlipped)postScale(-1f,1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            val full=RectF(0f,0f,bounds.outWidth.toFloat(),bounds.outHeight.toFloat())
            val oriented=RectF(full);orientation.mapRect(oriented)
            orientation.postTranslate(-oriented.left,-oriented.top)
            val inverse=Matrix();check(orientation.invert(inverse))
            val region=RectF(visible.left*oriented.width(),visible.top*oriented.height(),visible.right*oriented.width(),visible.bottom*oriented.height())
            inverse.mapRect(region)
            val rect=Rect(kotlin.math.floor(region.left).toInt().coerceIn(0,bounds.outWidth-1),
                kotlin.math.floor(region.top).toInt().coerceIn(0,bounds.outHeight-1),
                kotlin.math.ceil(region.right).toInt().coerceIn(1,bounds.outWidth),
                kotlin.math.ceil(region.bottom).toInt().coerceIn(1,bounds.outHeight))
            check(rect.width()>0 && rect.height()>0)
            val decoder=requireNotNull(BitmapRegionDecoder.newInstance(file.path,false))
            var bitmap: Bitmap?=null
            try {
                bitmap=requireNotNull(decoder.decodeRegion(rect,BitmapFactory.Options().apply {
                    inSampleSize=photoSampleSize(rect.width(),rect.height(),2048);inPreferredConfig=Bitmap.Config.ARGB_8888
                }))
                val local=Matrix().apply {if(exif.isFlipped)postScale(-1f,1f);postRotate(exif.rotationDegrees.toFloat())}
                if(exif.isFlipped || exif.rotationDegrees!=0) {
                    val transformed=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,local,true)
                    if(transformed!==bitmap)bitmap.recycle();bitmap=transformed
                }
                requireAccess()
                val position=RectF(rect);orientation.mapRect(position)
                position.set(position.left/oriented.width(),position.top/oriented.height(),position.right/oriented.width(),position.bottom/oriented.height())
                PhotoDetail(requireNotNull(bitmap),position)
            } catch(failure: Throwable) {bitmap?.recycle();throw failure} finally {decoder.recycle()}
        }
    }

    /** Read-only. ML bounds/sample/decode, plus EXIF orientation without rewriting the source. */
    private fun decode(file: File, maxSide: Int): DecodedPhoto {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "PHOTO_UNSUPPORTED" }
        val sample = photoSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options)) { "PHOTO_DECODE_FAILED" }
        try {
            val exif = ExifInterface(file)
            val degrees = exif.rotationDegrees
            if (exif.isFlipped || degrees != 0) {
                val matrix = Matrix().apply {
                    if (exif.isFlipped) postScale(-1f, 1f)
                    if (degrees != 0) postRotate(degrees.toFloat())
                }
                val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (oriented !== bitmap) bitmap.recycle()
                bitmap = oriented
            }
            val swap = degrees % 180 != 0
            return DecodedPhoto(bitmap, if (swap) bounds.outHeight else bounds.outWidth,
                if (swap) bounds.outWidth else bounds.outHeight)
        } catch (failure: Throwable) { bitmap.recycle(); throw failure }
    }

    /** Only this owned reconstructible cache. Never traverse private-media or catalog. */
    private fun prune(root: File) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= lastPrune && now - lastPrune < 60_000) return
        lastPrune = now
        val entries = root.listFiles()?.filter {
            it.name.matches(Regex("[0-9a-f]{64}\\.jpg")) && Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS)
        }.orEmpty()
        var total = entries.sumOf { it.length() }
        if (total <= 80L * 1024 * 1024) return
        for (entry in entries.sortedBy { it.lastModified() }) {
            if (total <= 64L * 1024 * 1024) break
            val bytes = entry.length()
            if (entry.delete()) total -= bytes
        }
    }
    suspend fun frame(media: MediaEntity,timeMs: Long,maxSide: Int=320): Bitmap=withContext(Dispatchers.IO) {
        requireAccess();require(media.kind=="VIDEO" && timeMs>=0 && maxSide in 64..1024)
        decoding.withPermit {
            val started=android.os.SystemClock.elapsedRealtime()
            try{
                val result=videoThumbnail(source(media),timeMs,maxSide)
                try {requireAccess();result} catch(error: Throwable) {result.recycle();throw error}
            }catch(c:kotlinx.coroutines.CancellationException){throw c}
            catch(e:Exception){
                diagnostics?.record(DiagnosticArea.VIEWER,DiagnosticEvent.VIDEO_FRAME_FAILED,
                    value=when(e){is SecurityException->1L;is java.io.FileNotFoundException->2L;is IllegalArgumentException->3L;is IllegalStateException->4L;else->5L},
                    total=maxSide.toLong(),durationMs=android.os.SystemClock.elapsedRealtime()-started)
                throw e
            }
        }
    }
    fun editorFrame(media: MediaEntity, positions: List<Long>, maxSide: Int, syncFirst: Boolean,
                    preferNonBlack: Boolean = false, stillWanted: () -> Boolean): VideoCoverFrame? {
        require(media.kind == "VIDEO" && positions.size in 1..3 && maxSide in 64..1024)
        if (!stillWanted() || !isAuthorized()) return null
        return withVideoRetriever(source(media)) { retriever ->
            var darkFallback: VideoCoverFrame? = null
            try {
                for (position in positions) {
                    if (!stillWanted() || !isAuthorized()) return@withVideoRetriever null
                    val mode = if (syncFirst) MediaMetadataRetriever.OPTION_CLOSEST_SYNC else MediaMetadataRetriever.OPTION_CLOSEST
                    val bitmap = try { retrieverFrame(retriever, position, maxSide, mode) }
                        catch (_: IllegalArgumentException) { continue }
                        catch (_: IllegalStateException) { continue }
                    if (!isAuthorized() || !stillWanted()) {
                        bitmap.recycle()
                        return@withVideoRetriever null
                    }
                    val decoded = VideoCoverFrame(position, bitmap)
                    if (!preferNonBlack || !almostBlack(bitmap)) return@withVideoRetriever decoded
                    if (darkFallback == null) darkFallback = decoded else bitmap.recycle()
                }
                darkFallback.also { darkFallback = null }
            } finally {
                darkFallback?.bitmap?.recycle()
            }
        }
    }

    /** Only generated cache entries; no traversal of unknown files or links. */
    private fun diskEntries(): List<File> {
        val root = File(app.cacheDir.canonicalFile, "photo-thumbnails")
        if (Files.notExists(root.toPath(), NOFOLLOW_LINKS)) return emptyList()
        check(Files.isDirectory(root.toPath(), NOFOLLOW_LINKS) && root.canonicalFile == root.absoluteFile)
        return root.listFiles()?.filter {
            (it.name.matches(Regex("[0-9a-f]{64}\\.jpg")) ||
                it.name.matches(Regex("photo-[0-9]+\\.tmp"))) &&
                Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS)
        } ?: throw java.io.IOException("Cannot read thumbnail cache")
    }

    suspend fun diskCacheBytes(): Long = withContext(Dispatchers.IO) {
        cacheWrites.withLock {
            requireAccess()
            diskEntries().sumOf { it.length() }
        }
    }

    suspend fun clearDiskCache(): Long = withContext(Dispatchers.IO) {
        cacheWrites.withLock {
            requireAccess()
            var removed = 0L
            for (file in diskEntries()) {
                requireAccess()
                val bytes = file.length()
                if (file.delete()) removed = Math.addExact(removed, bytes)
            }
            memory.evictAll();prefetched.evictAll()
            removed
        }
    }

    fun clearMemory() {memory.evictAll();prefetched.evictAll()}

    companion object {
        private val decoding = Semaphore(2)
        private val cacheWrites = Mutex()
        private var lastPrune = -60_000L
    }
}

internal fun photoSampleSize(width: Int, height: Int, maxSide: Int): Int {
    require(width > 0 && height > 0 && maxSide in 1..4096)
    var sample = 1
    while ((max(width, height).toLong() + sample - 1L) / sample > maxSide) {
        check(sample <= (1 shl 29)) { "PHOTO_DIMENSIONS_UNSUPPORTED" }
        sample *= 2
    }
    return sample
}

/** Size classes avoid a new cache entry for every pixel of a resize; requests are bounded. */
internal fun thumbnailBucket(width: Int,height: Int,sourceWidth: Int?,sourceHeight: Int?,crop: Boolean): Int {
    if(width<=0 || height<=0)return 0
    var required=max(width,height).toDouble()
    if(crop && sourceWidth!=null && sourceHeight!=null && sourceWidth>0 && sourceHeight>0) {
        val aspect=sourceWidth.toDouble()/sourceHeight
        required=max(required,max(width/aspect,height.toDouble())*max(1.0,aspect))
    }
    return when {
        required<=320 -> 320
        required<=640 -> 640
        else -> 1024
    }
}

/** Bounded deterministic fallback; timestamps stay inside the known duration. */
internal fun automaticThumbnailTimes(durationMs:Long?,seed:Int=0):List<Long> {
    val end=(durationMs ?: 0L).coerceAtLeast(0L)
    if(end<=1L)return listOf(0L)
    val offset=Math.floorMod(seed,6501)
    return List(3){i->
        val fraction=1500+(offset+i*2167)%6501
        ((end/10000)*fraction+(end%10000)*fraction/10000).coerceIn(0L,end-1)
    }.distinct()
}

/** Full-resolution fallback is forbidden for large or unknown dimensions. */
internal enum class VideoFrameMethod(val code:Long){SCALED(1),SCALED_SYNC(2),FULL(3),FULL_SYNC(4)}
internal fun videoFrameAttempts(sdk:Int,width:Int,height:Int,syncOnly:Boolean):List<VideoFrameMethod> = buildList{
    val full=width>0 && height>0 && width.toLong()*height<=2_500_000L
    if(!syncOnly){if(sdk>=27)add(VideoFrameMethod.SCALED);if(full)add(VideoFrameMethod.FULL)}
    if(sdk>=27)add(VideoFrameMethod.SCALED_SYNC)
    if(full)add(VideoFrameMethod.FULL_SYNC)
}
