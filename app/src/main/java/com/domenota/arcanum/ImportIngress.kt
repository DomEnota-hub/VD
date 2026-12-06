package com.domenota.arcanum

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Parcelable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.UUID

/** No untrusted text, filesystem paths, nested intents or web URLs are imported as media. */
@Suppress("DEPRECATION")
internal fun shareResultUris(data: Intent): List<Uri> {
    require(data.action == Intent.ACTION_SEND || data.action == Intent.ACTION_SEND_MULTIPLE)
    val uris = linkedSetOf<Uri>()
    if (data.action == Intent.ACTION_SEND) {
        val stream = if (Build.VERSION.SDK_INT >= 33)
            data.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else data.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri
        stream?.let { uris.add(it) }
    } else {
        val streams = if (Build.VERSION.SDK_INT >= 33)
            data.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else data.getParcelableArrayListExtra<Parcelable>(Intent.EXTRA_STREAM)?.mapNotNull { it as? Uri }
        streams?.forEach { uris.add(it) }
    }
    data.clipData?.let { clip ->
        for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let { uris.add(it) }
    }
    require(data.action != Intent.ACTION_SEND || uris.size <= 1) { "Ambiguous single share" }
    return uris.toList()
}

internal enum class IncomingImportKind { DOCUMENTS, SHARE }

/** Opaque pending intent; metadata and grants are inspected only in the authorized route. */
internal class IncomingImport internal constructor(val kind: IncomingImportKind, intent: Intent) {
    val id: String = UUID.randomUUID().toString()
    private val payload = Intent(intent)
    val draft=ImportDraft()
    /** Candidate grants only: the exact persisted write grant is still checked after confirmation. */
    fun offeredMoveWrites(authorized:()->Boolean):Set<String> {
        if(!authorized() || kind!=IncomingImportKind.DOCUMENTS)return emptySet()
        val required=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        if(payload.flags and required!=required)return emptySet()
        return documentResultUris(payload).map{it.toString()}.toSet()
    }
    /** Scoped permission only: no write grant from incoming shares or unselected documents. */
    fun persistConfirmedMoveWrites(context: android.content.Context,selected: Set<String>,authorized:()->Boolean) {
        if(kind!=IncomingImportKind.DOCUMENTS || !authorized())return
        val required=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if(payload.flags and required!=required || payload.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION==0)return
        for(uri in documentResultUris(payload)) {
            if(!authorized())throw ImportAccessDenied()
            if(uri.toString() !in selected || !supportedMoveDocument(context,uri) ||
                !android.provider.DocumentsContract.isDocumentUri(context,uri))continue
            try {context.contentResolver.takePersistableUriPermission(uri,required)}
            catch(_:SecurityException){ /* No grant: the original must remain until separately authorized. */ }
            catch(_:IllegalArgumentException){ /* Unsupported document provider. */ }
        }
    }
    suspend fun resolve(documents: DocumentSources): DocumentSelection =
        when (kind) {
            IncomingImportKind.DOCUMENTS -> documents.readResult(payload)
            IncomingImportKind.SHARE -> documents.readShare(payload)
        }
}

/**
 * Activity-scoped, memory only. Survives rotation/lock, not process death.
 * Do not put an incoming intent or its file names in saved state, logs or notifications.
 * Activity integration must not redeliver the initial share on rotation; busy inbox
 * must be reported to the user rather than silently replacing the pending selection.
 */
internal class ImportInbox : ViewModel() {
    private var pending by mutableStateOf<IncomingImport?>(null)
    val hasPending: Boolean get() = pending != null

    fun offerShare(intent: Intent): Boolean {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return false
        return offer(IncomingImportKind.SHARE, intent)
    }

    /** Caller passes only successful result from the registered document picker. */
    fun offerDocuments(intent: Intent): Boolean = offer(IncomingImportKind.DOCUMENTS, intent)

    private fun offer(kind: IncomingImportKind, intent: Intent): Boolean {
        if (pending != null) return false
        pending = IncomingImport(kind, intent)
        return true
    }

    fun authorizedRequest(isAuthorized: () -> Boolean): IncomingImport? =
        if (isAuthorized()) pending else null

    fun consume(id: String): Boolean {
        if (pending?.id != id) return false
        pending = null
        return true
    }

    override fun onCleared() {
        pending = null
        super.onCleared()
    }
}
