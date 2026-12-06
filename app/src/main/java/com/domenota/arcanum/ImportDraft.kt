package com.domenota.arcanum

import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.database.ImportMode

/** Unconfirmed choices stay in process memory, never in saved-instance state or logs. */
internal class ImportDraft {
    var confirming by mutableStateOf(false)
    val selection=GallerySelection()
    var mode by mutableStateOf<ImportMode?>(null)
    var policy by mutableStateOf(if(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)ImportDuplicatePolicy.SKIP else ImportDuplicatePolicy.ASK)
    var assignments by mutableStateOf(ImportAssignments())
    var editingAssignment by mutableStateOf<String?>(null)
    var pendingIds by mutableStateOf<Set<String>?>(null)
    var chooseSeries by mutableStateOf(false)
    var seriesId by mutableStateOf<String?>(null)
    var season by mutableStateOf("1")
    var episode by mutableStateOf("1")
    var sourceIdentity:List<ImportSource>?=null
    fun defaultMode(context:Context):ImportMode=if(transferPrefs(context).getString("import_mode","MOVE")=="COPY")ImportMode.COPY else ImportMode.MOVE
    fun closeConfirmation(){
        confirming=false;mode=null;policy=if(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)ImportDuplicatePolicy.SKIP else ImportDuplicatePolicy.ASK
        assignments=ImportAssignments();editingAssignment=null;pendingIds=null;chooseSeries=false;seriesId=null;season="1";episode="1";sourceIdentity=null
    }
    fun reset(){closeConfirmation();selection.clear()}
}
internal class GalleryDraftOwner:ViewModel(){
    var session by mutableStateOf<String?>(null);private set
    var draft by mutableStateOf(ImportDraft());private set
    fun change(value:String?){
        if(session==value)return
        draft.reset()
        draft=ImportDraft()
        session=value
    }
    override fun onCleared(){draft.reset();super.onCleared()}
}
