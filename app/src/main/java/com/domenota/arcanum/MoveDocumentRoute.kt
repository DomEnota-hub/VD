package com.domenota.arcanum
import android.content.Context
import android.net.Uri
import android.content.pm.ApplicationInfo
import android.provider.DocumentsContract
/** Exact document URI from a trusted Android provider. Third-party sources remain COPY-only until verified. */
internal fun supportedMoveDocument(context:Context, uri:Uri):Boolean = runCatching {
    if(uri.scheme!="content" || uri.query!=null || uri.fragment!=null ||
        uri.pathSegments.size!=2 || uri.pathSegments[0]!="document" ||
        !DocumentsContract.isDocumentUri(context,uri)) false
    else {
        val provider=context.packageManager.resolveContentProvider(uri.authority ?: "",0)
        val flags=provider?.applicationInfo?.flags ?: 0
        uri.authority in setOf("com.android.externalstorage.documents","com.android.providers.downloads.documents","com.android.providers.media.documents") ||
            (flags and ApplicationInfo.FLAG_SYSTEM)!=0
    }
}.getOrDefault(false)
