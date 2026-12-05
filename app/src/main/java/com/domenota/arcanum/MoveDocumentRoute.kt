package com.domenota.arcanum

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

private val systemDocumentAuthorities=setOf("com.android.externalstorage.documents","com.android.providers.downloads.documents","com.android.providers.media.documents")

/** Previously accepted providers may finish a fresh explicit MOVE in a batch.
 * Other platform DocumentsProviders require an individual foreground confirmation.
 */
internal fun automaticMoveDocument(uri:Uri):Boolean=uri.authority in systemDocumentAuthorities

/** Structural admission only, never grants write or establishes removal proof.
 * Ordinary FileProvider/share URLs, tree/folder URIs, web links and virtual documents
 * cannot be deleted by guessing a path. Additional SAF providers must implement
 * Android's DocumentsProvider security contract, then pass fresh metadata and byte proof.
 */
internal fun supportedMoveDocument(context:Context,uri:Uri):Boolean = runCatching {
    val authority=uri.authority ?: return@runCatching false
    if(uri.scheme!="content" || uri.query!=null || uri.fragment!=null ||
        uri.pathSegments.size!=2 || uri.pathSegments[0]!="document" ||
        !DocumentsContract.isDocumentUri(context,uri))return@runCatching false
    val id=DocumentsContract.getDocumentId(uri)
    if(id.isBlank() || DocumentsContract.buildDocumentUri(authority,id)!=uri)return@runCatching false
    if(automaticMoveDocument(uri))return@runCatching true
    val provider=context.packageManager.resolveContentProvider(authority,0) ?: return@runCatching false
    provider.exported && provider.grantUriPermissions &&
        provider.readPermission=="android.permission.MANAGE_DOCUMENTS" &&
        provider.writePermission=="android.permission.MANAGE_DOCUMENTS"
}.getOrDefault(false)

/** Read-only capability/revision check. No path, name, or provider result is logged.
 * A provider without an exact stable ID, known size, modification revision, supported
 * media MIME and delete capability is COPY-only.
 */
internal fun readMoveDocumentRevision(context:Context,target:Uri):MoveSourceRevision {
    require(supportedMoveDocument(context,target))
    val id=DocumentsContract.getDocumentId(target)
    val cols=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_FLAGS)
    return context.contentResolver.query(target,cols,null,null,null)?.use {c->
        check(c.moveToFirst() && (0..4).none{c.isNull(it)} && c.getString(0)==id)
        val flags=c.getInt(4)
        check(flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE!=0 &&
            flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT==0)
        val modified=c.getLong(3)
        val mime=c.getString(2)
        check(modified>0L && sourceKind(mime)!=null)
        val revision=MoveSourceRevision("document:${target.authority}:$id:$modified",c.getLong(1),mime)
        check(revision.size>=0L && !c.moveToNext())
        revision
    } ?: throw IOException("SOURCE_IDENTITY_UNAVAILABLE")
}
