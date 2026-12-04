package com.domenota.arcanum

import android.content.Context
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.PrivateFileStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Only a catalog-owned regular file, no arbitrary URI, no temp full-file copy. */
internal fun ownedViewerFile(context: Context, item: MediaEntity, kind: String): File {
    require(item.kind == kind && kind in setOf("IMAGE", "VIDEO", "PDF"))
    require(item.storageName == "${item.id}.bin")
    val file = try { PrivateFileStore(context.applicationContext).fileByStorageName(item.storageName) }
    catch (_: IllegalArgumentException) { throw IOException("PRIVATE_VIEWER_PATH_REJECTED") }
    if (!Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) || file.length() != item.sizeBytes)
        throw IOException("PRIVATE_VIEWER_FILE_UNAVAILABLE")
    return file
}

internal fun viewerFailureCode(failure: Throwable, fallback: String): String = when {
    failure is ImportAccessDenied -> "VIEWER_ACCESS_DENIED"
    failure is OutOfMemoryError -> "VIEWER_MEMORY_LIMIT"
    failure.message in setOf("PRIVATE_VIEWER_PATH_REJECTED", "PRIVATE_VIEWER_FILE_UNAVAILABLE",
        "PHOTO_UNSUPPORTED", "PHOTO_DECODE_FAILED", "PHOTO_DIMENSIONS_UNSUPPORTED") ->
        requireNotNull(failure.message)
    failure is SecurityException -> "VIEWER_FILE_PERMISSION"
    failure is IOException -> "VIEWER_FILE_IO"
    else -> fallback
}

internal fun viewerRenderSize(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    require(width > 0 && height > 0 && maxSide in 1..2048)
    val ratio = minOf(1.0, maxSide.toDouble() / maxOf(width, height))
    return (width * ratio).toInt().coerceAtLeast(1) to (height * ratio).toInt().coerceAtLeast(1)
}

/** A playback resume point is not evidence that the video was actually watched. */
internal fun videoResumePosition(position: Long, duration: Long): Long {
    if (duration <= 0L) return 0L
    return position.coerceIn(0L, duration)
}
