package com.domenota.arcanum

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.domenota.arcanum.database.*

/** Queries/IDs stay only in this process-local VM, hidden by the entry gate.
 * No search history or personal metadata in saved-instance state/preferences. */
internal class LibrarySessionStore: ViewModel() {
    private val sessions=java.util.LinkedHashMap<String,LibrarySession>(24,.75f,true)
    fun liveIds(): List<String> = sessions.values.flatMap {listOf(it.selectionId,bulkUndoSession(it.selectionId))}.ifEmpty {listOf("__none__")}
    fun obtain(key: String,sort: LibrarySort,ascending: Boolean?): LibrarySession {
        sessions[key]?.let {return it}
        val value=LibrarySession(sort,ascending);sessions[key]=value
        if(sessions.size>24) sessions.remove(sessions.keys.first())
        return value
    }
}
internal class LibrarySession(initialSort: LibrarySort,initialAscending: Boolean?) {
    val typed=mutableStateOf("");val applied=mutableStateOf("")
    val kind=mutableStateOf(LibraryKind.ALL);val sort=mutableStateOf(initialSort)
    val ascending=mutableStateOf(initialAscending);val filters=mutableStateOf(LibraryQuery())
    val viewing=mutableStateOf<MediaEntity?>(null)
    val selecting=mutableStateOf(false)
    val autoPlay=mutableStateOf(false)
    val selectionId=java.util.UUID.randomUUID().toString()
    val navigation=kotlinx.coroutines.sync.Mutex()
    var firstIndex=0;var firstOffset=0
    var firstId:String?=null
    var lastQuery:LibraryQuery?=null
    val searchOpen=mutableStateOf(false)
    val annotationResults=mutableStateOf(false)
    val actorTags = mutableStateOf(emptySet<String>())
    val actorTagMatch = mutableStateOf(MatchMode.ALL)
}

/** Revalidate the retained row after the foreground gate opens. Use current
 * metadata and file identity, retaining a more recent in-process checkpoint
 * only when it belongs to exactly the same video payload. */
internal fun restoreSessionViewer(retained:MediaEntity,current:MediaEntity?,section:LibraryScope):MediaEntity?{
    if(current==null || current.id!=retained.id || current.kind!=retained.kind ||
        current.kind !in setOf("VIDEO","IMAGE","PDF") ||
        (section==LibraryScope.TRASH)!=(current.trashedAt!=null))return null
    if(current.kind=="VIDEO" && current.sha256==retained.sha256 && current.sha256!=null &&
        current.trashedAt==null && retained.positionMs!=current.positionMs){
        return current.copy(positionMs=retained.positionMs,durationMs=retained.durationMs ?: current.durationMs)
    }
    return current
}
