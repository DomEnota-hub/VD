package com.domenota.arcanum

import android.content.Context
import android.net.Uri
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Explicit, journaled private removal. No external delete or background purge. */
internal class PrivateRemovalCoordinator(context: Context,private val db: CatalogDatabase,
    private val authorized: ()->Boolean) {
    private val app=context.applicationContext
    private val diagnostics=(context.applicationContext as? ArcanumApplication)?.diagnostics
    private val files=PrivateFileStore(context.applicationContext)
    private val dao=db.privateRemovalDao()
    private suspend fun access() {
        currentCoroutineContext().ensureActive()
        requireCatalogAccess(authorized)
    }
    suspend fun purge(id: String,stamp: Long): Boolean=TransferCoordinator.consumer.withLock {
        access();check(TransferAcceptance.PERMANENT_TRASH_PURGE)
        diagnostics?.record(DiagnosticArea.STORAGE,DiagnosticEvent.PURGE_STARTED)
        try {
            val record=dao.preparePurge(id,stamp,System.currentTimeMillis(),authorized)
            val ok=deleteOwned(record)
            diagnostics?.record(DiagnosticArea.STORAGE,if(ok) DiagnosticEvent.PURGE_FINISHED else DiagnosticEvent.PURGE_FAILED)
            ok
        } catch(c:CancellationException){throw c} catch(e:Exception){
            diagnostics?.record(DiagnosticArea.STORAGE,DiagnosticEvent.PURGE_FAILED)
            throw e
        }
    }
    /** Bounded keyset pages; selection rows cascade only for completed removals. */
    suspend fun purgeSelection(session: String): Pair<Int,Int> {
        access();check(TransferAcceptance.PERMANENT_TRASH_PURGE)
        var after: String?=null
        var removed=0;var failed=0
        while(true) {
            access()
            val ids=db.selectionDao().page(session,after,100)
            if(ids.isEmpty())break
            for(id in ids) {
                access()
                try {
                    val stamp=requireNotNull(db.mediaDao().find(id)?.trashedAt)
                    if(purge(id,stamp))removed++ else failed++
                }catch(c: CancellationException){throw c}
                catch(_: Exception){failed++}
            }
            after=ids.last()
        }
        return removed to failed
    }

    /** Process only the explicitly confirmed cutoff, never newly expired rows. */
    suspend fun purgeExpired(through: Long): Pair<Int,Int> {
        access();check(TransferAcceptance.PERMANENT_TRASH_PURGE)
        require(through in 0..System.currentTimeMillis())
        var after: TrashStamp?=null
        var removed=0;var failed=0
        while(true) {
            access()
            val page=db.trashDao().expiredPage(through,after,100)
            if(page.isEmpty())break
            for(stamp in page) {
                access()
                try {
                    if(purge(stamp.id,stamp.trashedAt))removed++ else failed++
                }catch(c: CancellationException){throw c}
                catch(_: Exception){failed++}
            }
            after=page.last()
        }
        return removed to failed
    }

    /** Caller holds the transfer mutex. Revalidate the published destination
     * after recording the intent and before unlinking the private file. */
    suspend fun completeExportLocked(itemId: String,verifyDestination: suspend ()->Boolean) {
        access();check(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
        val record=dao.prepareExport(itemId,System.currentTimeMillis(),authorized)
        check(deleteOwned(record,verifyDestination))
    }

    private suspend fun deleteOwned(record: PrivateRemovalEntity,verifyDestination: (suspend ()->Boolean)?=null): Boolean {
        access()
        val path=withContext(Dispatchers.IO) {files.fileByStorageName(record.storageName)}
        if(withContext(Dispatchers.IO){!Files.notExists(path.toPath(),NOFOLLOW_LINKS)}) {
            check(withContext(Dispatchers.IO){Files.isRegularFile(path.toPath(),NOFOLLOW_LINKS)})
            check(files.verifyStorageName(record.storageName,record.sizeBytes,record.sha256)) {"PRIVATE_SOURCE_CHANGED"}
        }
        if(record.purpose=="EXPORT")
            check(requireNotNull(verifyDestination).invoke()) {"EXPORT_PUBLICATION_UNVERIFIED"}
        access()
        VideoPresentationStore.remove(app,record.mediaId,authorized)
        check(files.remove(Uri.fromFile(path).toString())) {"PRIVATE_REMOVAL_FAILED"}
        return dao.finish(record,authorized)
    }
}
