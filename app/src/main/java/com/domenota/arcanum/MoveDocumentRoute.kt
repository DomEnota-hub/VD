package com.domenota.arcanum
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
/** Exact document URI from a trusted Android provider. Third-party sources remain COPY-only until verified. */
internal fun supportedMoveDocument(context:Context, uri:Uri):Boolean = runCatching {
    if(uri.scheme!="content" || uri.query!=null || uri.fragment!=null ||
        uri.pathSegments.size!=2 || uri.pathSegments[0]!="document" ||
        !DocumentsContract.isDocumentUri(context,uri)) false
    else {
        uri.authority in setOf("com.android.externalstorage.documents","com.android.providers.downloads.documents","com.android.providers.media.documents")
    }
}.getOrDefault(false)
