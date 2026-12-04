package com.domenota.arcanum

import android.content.Context
import android.net.Uri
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
    val file = PrivateFileStore(context.applicationContext).file(Uri.fromFile(
        File(File(context.applicationContext.filesDir, "private-media"), item.storageName)).toString())
    if (!Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) || file.length() != item.sizeBytes)
        throw IOException("PRIVATE_VIEWER_FILE_UNAVAILABLE")
    return file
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
