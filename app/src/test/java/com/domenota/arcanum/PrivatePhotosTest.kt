package com.domenota.arcanum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Real PNG/JPEG decode through Android native graphics; no Room or inserted media fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrivatePhotosTest {
    private lateinit var app: Context
    @Before fun prepare() {
        app = ApplicationProvider.getApplicationContext()
        File(app.filesDir, "private-media").deleteRecursively()
        File(app.cacheDir, "photo-thumbnails").deleteRecursively()
    }
    private fun source(name: String = "photo.png", width: Int = 800, height: Int = 400): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        return File(app.cacheDir, name).also { file ->
            FileOutputStream(file).use { assertTrue(bitmap.compress(if (name.endsWith("jpg"))
                Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 95, it)) }
            bitmap.recycle()
        }
    }
    private suspend fun imported(id: String, source: File): MediaEntity {
        val saved = PrivateFileStore(app).importFile(id, source)
        return MediaEntity(id,"IMAGE","$id.bin",source.name,source.name,
            if (source.extension == "jpg") "image/jpeg" else "image/png",saved.sizeBytes,1,sha256=saved.sha256)
    }
    @Test fun actualPhotoAndCachedThumbnailPreservePixelsAndOriginalBytes() = runBlocking {
        val source = source(); val original = source.readBytes(); val row = imported("photo",source)
        val photos = PrivatePhotos(app) { true }
        val image = photos.photo(row)
        assertEquals(800,image.sourceWidth); assertEquals(400,image.sourceHeight)
        assertEquals(Color.GREEN,image.bitmap.getPixel(400,200))
        val thumb = photos.thumbnail(row)
        assertTrue(thumb.width <= 320 && thumb.height <= 320)
        assertEquals(Color.GREEN,thumb.getPixel(thumb.width/2,thumb.height/2))
        assertSame(thumb,photos.thumbnail(row))
        val cached = PrivatePhotos(app) { true }.thumbnail(row)
        assertTrue(cached.width <= 320 && cached.height <= 320)
        assertEquals(1,File(app.cacheDir,"photo-thumbnails").listFiles()!!.count { it.extension == "jpg" })
        assertArrayEquals(original,source.readBytes())
        assertArrayEquals(original,File(app.filesDir,"private-media/${row.storageName}").readBytes())
        image.bitmap.recycle()
    }
    @Test fun measuredThumbnailBucketsAreBoundedAndAccountForCrop() {
        assertEquals(0,thumbnailBucket(0,500,null,null,false))
        assertEquals(320,thumbnailBucket(300,300,null,null,false))
        assertEquals(640,thumbnailBucket(321,300,null,null,false))
        assertEquals(640,thumbnailBucket(300,300,800,400,true))
        assertEquals(1024,thumbnailBucket(1080,1920,1,10000,true))
        assertEquals(320,thumbnailBucket(300,300,800,400,false))
    }

    @Test fun largeThumbnailDoesNotReuseSmallCacheAndStillRequiresAuthorization() = runBlocking {
        val original=source(width=1600,height=800)
        val before=original.readBytes()
        val row=imported("large-thumbnail",original)
        var allowed=true
        val photos=PrivatePhotos(app){allowed}
        val small=photos.thumbnail(row)
        val large=photos.thumbnail(row,1024)
        assertTrue(small.width<=320)
        assertTrue(large.width>small.width && large.width<=1024)
        assertSame(large,photos.thumbnail(row,1024))
        assertEquals(2,File(app.cacheDir,"photo-thumbnails").listFiles()!!.count {it.extension=="jpg"})
        val fresh=PrivatePhotos(app){true}.thumbnail(row,1024)
        assertEquals(large.width,fresh.width)
        allowed=false
        assertTrue(runCatching {photos.thumbnail(row,1024)}.exceptionOrNull() is ImportAccessDenied)
        assertArrayEquals(before,File(app.filesDir,"private-media/${row.storageName}").readBytes())
        assertArrayEquals(before,original.readBytes())
    }

    @Test fun prefetchedPhotoIsConsumedAndStillRequiresLiveAccess() = runBlocking {
        val original=source()
        val row=imported("prefetch",original)
        var allowed=true
        val photos=PrivatePhotos(app){allowed}
        photos.prefetch(row)
        allowed=false
        assertTrue(runCatching {photos.photo(row)}.exceptionOrNull() is ImportAccessDenied)
        allowed=true
        val first=photos.photo(row)
        val second=photos.photo(row)
        assertNotSame(first.bitmap,second.bitmap)
        assertEquals(Color.GREEN,first.bitmap.getPixel(400,200))
        assertEquals(Color.GREEN,second.bitmap.getPixel(400,200))
        assertArrayEquals(original.readBytes(),File(app.filesDir,"private-media/${row.storageName}").readBytes())
        first.bitmap.recycle();second.bitmap.recycle()
    }
    @Test fun cacheCleanupOnlyRemovesDerivedEntriesAndPreservesOriginals() = runBlocking {
        val original=source()
        val row=imported("cache-cleanup",original)
        val photos=PrivatePhotos(app) { true }
        photos.thumbnail(row)
        val root=File(app.cacheDir,"photo-thumbnails")
        val unrelated=File(root,"unrelated.dat").apply {writeText("keep")}
        val owned=File(app.filesDir,"private-media/${row.storageName}")
        val link=File(root,"a".repeat(64)+".jpg")
        java.nio.file.Files.createSymbolicLink(link.toPath(),owned.toPath())
        try {
            val bytes=photos.diskCacheBytes()
            assertTrue(bytes>0)
            assertEquals(bytes,photos.clearDiskCache())
            assertEquals(0L,photos.diskCacheBytes())
            assertTrue(unrelated.isFile)
            assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
            assertArrayEquals(original.readBytes(),owned.readBytes())
            assertTrue(photos.thumbnail(row).width<=320)
            assertTrue(photos.diskCacheBytes()>0)
        } finally {java.nio.file.Files.deleteIfExists(link.toPath())}
    }

    @Test fun importedMediaOpensThroughAliasedAndroidFilesDirectory() = runBlocking {
        val alias = File(app.cacheDir, "files-alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(), app.filesDir.canonicalFile.toPath())
        try {
            val wrapped = object : android.content.ContextWrapper(app) {
                override fun getApplicationContext(): Context = this
                override fun getFilesDir(): File = alias
            }
            val original = source()
            val row = imported("alias-photo", original)
            val photos = PrivatePhotos(wrapped) { true }
            val image = photos.photo(row)
            assertEquals(Color.GREEN, image.bitmap.getPixel(400, 200))
            assertTrue(photos.thumbnail(row).width <= 320)
            assertEquals(File(app.filesDir.canonicalFile, "private-media/${row.storageName}"),
                ownedViewerFile(wrapped, row, "IMAGE"))
            assertTrue(runCatching { ownedViewerFile(wrapped, row.copy(storageName = "../alias-photo.bin"), "IMAGE") }.isFailure)
            assertArrayEquals(original.readBytes(), ownedViewerFile(wrapped, row, "IMAGE").readBytes())
            image.bitmap.recycle()
        } finally { java.nio.file.Files.deleteIfExists(alias.toPath()) }
    }

    @Test fun inaccessibleDerivedCacheDoesNotPreventThumbnail() = runBlocking {
        val original = source()
        val row = imported("cache-fallback", original)
        File(app.cacheDir, "photo-thumbnails").writeText("blocked")
        val bitmap = PrivatePhotos(app) { true }.thumbnail(row)
        assertTrue(bitmap.width <= 320 && bitmap.height <= 320)
        assertEquals(Color.GREEN, bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
        assertArrayEquals(original.readBytes(), File(app.filesDir, "private-media/${row.storageName}").readBytes())
    }

    @Test fun jpegExifIsAppliedWithoutRewritingEitherCopy() = runBlocking {
        val source = source("rotation.jpg",60,20)
        ExifInterface(source).apply { setAttribute(ExifInterface.TAG_ORIENTATION,"6"); saveAttributes() }
        val original=source.readBytes();val row=imported("rotated",source)
        val image=PrivatePhotos(app) { true }.photo(row)
        assertEquals(20,image.sourceWidth);assertEquals(60,image.sourceHeight)
        assertEquals(20,image.bitmap.width);assertEquals(60,image.bitmap.height)
        assertArrayEquals(original,source.readBytes())
        assertArrayEquals(original,File(app.filesDir,"private-media/${row.storageName}").readBytes())
        image.bitmap.recycle()
    }
    @Test fun lockedDecoderDoesNotCreateStorageOrCache() = runBlocking {
        val row=MediaEntity("photo","IMAGE","photo.bin","Photo","photo.png","image/png",1,1)
        val photos=PrivatePhotos(app) { false }
        assertTrue(runCatching { photos.photo(row) }.exceptionOrNull() is ImportAccessDenied)
        assertTrue(runCatching { photos.thumbnail(row) }.exceptionOrNull() is ImportAccessDenied)
        assertFalse(File(app.filesDir,"private-media").exists())
        assertFalse(File(app.cacheDir,"photo-thumbnails").exists())
    }
    @Test fun revocationAfterDecodeDiscardsResultAndRetainsSource() = runBlocking {
        val source=source();val original=source.readBytes();val row=imported("revoked",source)
        var checks=0
        val photos=PrivatePhotos(app) { ++checks < 3 }
        assertTrue(runCatching { photos.photo(row) }.exceptionOrNull() is ImportAccessDenied)
        assertEquals(3,checks)
        assertArrayEquals(original,source.readBytes())
        assertArrayEquals(original,File(app.filesDir,"private-media/${row.storageName}").readBytes())
    }
    @Test fun malformedFileAndOutsideStorageNeverChangeTheOnlyCopy() = runBlocking {
        val source=File(app.cacheDir,"broken.png").apply { writeText("not an image") }
        val original=source.readBytes();val row=imported("broken",source)
        val photos=PrivatePhotos(app) { true }
        assertTrue(runCatching { photos.photo(row) }.isFailure)
        assertTrue(runCatching { photos.photo(row.copy(storageName="../../cache/broken.png")) }.isFailure)
        assertArrayEquals(original,source.readBytes())
        assertArrayEquals(original,File(app.filesDir,"private-media/${row.storageName}").readBytes())
    }
    @Test fun sampleBoundsAreLimitedForLargeDimensionsAndInvalidInputIsRejected() {
        assertEquals(1,photoSampleSize(320,160,320))
        assertEquals(4,photoSampleSize(800,400,320))
        assertEquals(2,photoSampleSize(321,160,320))
        for (dimension in listOf(1,320,321,4096,100_000,Int.MAX_VALUE)) {
            val sample=photoSampleSize(dimension,1,320)
            assertTrue(sample > 0 && sample and (sample-1) == 0)
            assertTrue((dimension.toLong()+sample-1)/sample <= 320)
        }
        assertTrue(runCatching { photoSampleSize(0,1,320) }.isFailure)
        assertTrue(runCatching { photoSampleSize(1,1,0) }.isFailure)
        assertTrue(runCatching { photoSampleSize(Int.MAX_VALUE,1,1) }.isFailure)
    }
    @Test fun videoFrameFallbackPrioritizesExactAndNeverAllocatesUnboundedFullFrame(){
        assertEquals(listOf(VideoFrameMethod.SCALED,VideoFrameMethod.FULL,VideoFrameMethod.SCALED_SYNC,VideoFrameMethod.FULL_SYNC),
            videoFrameAttempts(36,1920,1080,false))
        assertEquals(listOf(VideoFrameMethod.SCALED,VideoFrameMethod.SCALED_SYNC),videoFrameAttempts(36,3840,2160,false))
        assertEquals(listOf(VideoFrameMethod.SCALED_SYNC),videoFrameAttempts(36,3840,2160,true))
        assertEquals(listOf(VideoFrameMethod.FULL,VideoFrameMethod.FULL_SYNC),videoFrameAttempts(26,1280,720,false))
        assertTrue(videoFrameAttempts(26,3840,2160,false).isEmpty())
        assertTrue(videoFrameAttempts(26,0,0,false).isEmpty())
    }

}
