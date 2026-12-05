package com.domenota.arcanum

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Advisory only: never grants permissions, records removal intent or deletes files. */
internal data class MovePreflight(val candidates:Int=0,val needsAccess:Int=0,val unsupported:Int=0,val manual:Int=0)

internal suspend fun inspectMoveSources(context:Context,sources:List<ImportSource>,
    offeredWrites:Set<String>,authorized:()->Boolean):MovePreflight=withContext(Dispatchers.IO) {
    var candidates=0;var needsAccess=0;var unsupported=0;var manual=0
    val resolver=context.contentResolver
    for(source in sources) {
        currentCoroutineContext().ensureActive()
        if(!authorized())throw ImportAccessDenied()
        val uri=Uri.parse(source.uri)
        val path=uri.pathSegments
        when {
            Build.VERSION.SDK_INT>=30 && uri.authority=="media" && uri.query==null && uri.fragment==null &&
                path.size==4 && path[0] in MediaStore.getExternalVolumeNames(context) &&
                path[1] in setOf("images","video") && path[2]=="media" &&
                path[3].toLongOrNull()?.let{it>=0}==true -> {
                if(!hasOriginalMediaAccess(context))needsAccess++
                else {
                    try {
                        val revision=AndroidMoveSources(context,com.domenota.arcanum.database.SourceRemovalRoute.MEDIASTORE).revision(source.uri)
                        if((source.size==null || source.size==revision.size) && source.mime.equals(revision.mime,ignoreCase=true))candidates++
                        else unsupported++
                    }catch(c:kotlinx.coroutines.CancellationException){throw c}
                    catch(_:SecurityException){needsAccess++}
                    catch(_:Exception){unsupported++}
                }
            }
            supportedMoveDocument(context,uri) && DocumentsContract.isDocumentUri(context,uri) &&
                path.size==2 && path[0]=="document" && uri.query==null && uri.fragment==null -> {
                try {
                    val revision=readMoveDocumentRevision(context,uri)
                    if((source.size!=null && source.size!=revision.size) || !source.mime.equals(revision.mime,ignoreCase=true))unsupported++
                    else if(source.uri in offeredWrites || AndroidMoveSources(context,
                        com.domenota.arcanum.database.SourceRemovalRoute.DOCUMENT).hasDocumentWrite(source.uri)) {
                        if(automaticMoveDocument(uri))candidates++ else manual++
                    } else needsAccess++
                }catch(c:kotlinx.coroutines.CancellationException){throw c}
                catch(_:SecurityException){needsAccess++}
                catch(_:Exception){unsupported++}
            }
            else -> unsupported++
        }
    }
    if(!authorized())throw ImportAccessDenied()
    MovePreflight(candidates,needsAccess,unsupported,manual)
}
