package com.domenota.arcanum

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat

internal fun hasOriginalMediaAccess(context: Context): Boolean =
    Build.VERSION.SDK_INT<29 || ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_MEDIA_LOCATION)==PackageManager.PERMISSION_GRANTED

/** Only canonical shared MediaStore image/video items. Never mutate the saved source URI. */
internal fun originalReadUri(source: String,sdk: Int,granted: Boolean): String {
    if(Build.VERSION.SDK_INT<29 || sdk<29 || !granted)return source
    val uri=Uri.parse(source)
    val p=uri.pathSegments
    if(uri.scheme!="content" || uri.authority!="media" || uri.query!=null || uri.fragment!=null ||
        p.size!=4 || p[1] !in setOf("images","video") || p[2]!="media" ||
        p[3].toLongOrNull()?.let {it>=0}!=true)return source
    return MediaStore.setRequireOriginal(uri).toString()
}
internal fun originalImportUri(context: Context,source: String): String =
    originalReadUri(source,Build.VERSION.SDK_INT,hasOriginalMediaAccess(context))
