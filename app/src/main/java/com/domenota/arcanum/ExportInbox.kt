package com.domenota.arcanum

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.UUID

/** Memory-only opaque picker result. No provider or Room access before entry gate. */
internal data class ExportDraft(val id: String,val mediaIds: List<String>,val folder: Uri?=null,val flags: Int=0,val copyOnly: Boolean=false,val selectionId: String?=null,val initialBatch: String?=null)
internal class ExportInbox: ViewModel() {
    var draft by mutableStateOf<ExportDraft?>(null)
        private set
    fun offer(ids: List<String>,copyOnly: Boolean=false): Boolean {
        if(draft!=null || ids.size>500) return false
        draft=ExportDraft(UUID.randomUUID().toString(),ids.distinct(),copyOnly=copyOnly);return true
    }
    fun offerHistory(batch: String): Boolean {
        if(draft!=null || batch.isBlank())return false
        draft=ExportDraft(UUID.randomUUID().toString(),emptyList(),initialBatch=batch);return true
    }
    fun offerSelection(session: String,copyOnly: Boolean): Boolean {
        if(draft!=null || session.isBlank())return false
        draft=ExportDraft(UUID.randomUUID().toString(),emptyList(),copyOnly=copyOnly,selectionId=session);return true
    }
    fun receive(intent: Intent?) {
        val current=draft ?: return
        val uri=intent?.data ?: return
        if(uri.scheme!="content") return
        draft=current.copy(folder=uri,flags=intent.flags)
    }
    fun clear() { draft=null }
}
