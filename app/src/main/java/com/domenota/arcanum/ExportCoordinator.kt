package com.domenota.arcanum

import android.content.Context
import android.net.Uri
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Serialized, resumable copy/publication. No source removal or hidden sharing.
 * Recovery never guesses the outcome of create/rename and never deletes staging. */
internal class ExportCoordinator(context: Context,private val db: CatalogDatabase,
    private val authorized: () -> Boolean) {
    private val app=context.applicationContext
    private val files=PrivateFileStore(app)
    private suspend fun ready(batch: String) {
        currentCoroutineContext().ensureActive()
        if(!authorized() || db.exportDao().batch(batch)?.state!="RUNNING") throw ExportPaused()
    }
    suspend fun drain(batchId: String,maxItems: Int=32)=TransferCoordinator.consumer.withLock {
        require(maxItems in 1..256)
        val dao=db.exportDao()
        ready(batchId)
        dao.reconcileCreating(batchId)
        val batch=requireNotNull(dao.batch(batchId))
        val folder=withContext(Dispatchers.IO) { SafExportFolder(app,Uri.parse(batch.treeUri)) }
        var handled=0
        try {
            while(handled<maxItems) {
                ready(batchId)
                var row=dao.next(batchId) ?: break
                val media=requireNotNull(db.mediaDao().find(row.mediaId))
                check(media.trashedAt==null && media.sha256!=null) { "EXPORT_SOURCE_UNAVAILABLE" }
                if(row.state=="QUEUED") {
                    // Intent committed before the provider side effect. An unknown create
                    // outcome is review-only, never repeated by recovery.
                    check(dao.beginCreate(row.id)==1)
                    val parent=withContext(Dispatchers.IO) {
                        ready(batchId)
                        when(batch.layout) {
                            "FLAT" -> folder.root
                            "KIND" -> folder.subfolder(when(media.kind) { "IMAGE" -> "Фото"; "VIDEO" -> "Видео"; else -> "PDF" })
                            "CATEGORY" -> folder.subfolder(db.organizationDao().materialMetadata(media).category.ifBlank { "Без категории" })
                            else -> error("EXPORT_LAYOUT_UNSUPPORTED")
                        }
                    }
                    ready(batchId)
                    val uri=withContext(Dispatchers.IO) { folder.createStage(parent,row.id,media.mimeType) }
                    check(dao.reserve(row.id,uri.toString())==1)
                    row=requireNotNull(dao.item(row.id))
                }
                val uri=Uri.parse(requireNotNull(row.destinationUri))
                val target=folder.target(uri,media.sizeBytes) {
                    if(!authorized()) throw ExportPaused()
                }
                if(row.state in setOf("RESERVED","COPYING")) {
                    ready(batchId);check(dao.beginCopy(row.id)==1)
                    val receipt=files.copyToNewExport(media.storageName,media.sizeBytes,requireNotNull(media.sha256),target,
                        isAuthorized=authorized,onProgress={ bytes -> ready(batchId);dao.progress(row.id,bytes) })
                    ready(batchId)
                    check(dao.verified(row.id,receipt.sizeBytes,receipt.sha256)==1)
                    row=requireNotNull(dao.item(row.id))
                }
                ready(batchId)
                check(target.verify(requireNotNull(row.verifiedSize),requireNotNull(row.verifiedSha256))) { "EXPORT_READBACK_FAILED" }
                ready(batchId)
                val finalName=withContext(Dispatchers.IO) { folder.availableName(folder.parent(uri),row.name) }
                check(dao.beginPublish(row.id,finalName)==1)
                ready(batchId)
                val published=withContext(Dispatchers.IO) { folder.publish(uri,finalName) }
                // Rename may change document ID; always read the returned object again.
                val final=folder.target(published,media.sizeBytes) { if(!authorized()) throw ExportPaused() }
                check(final.verify(media.sizeBytes,requireNotNull(media.sha256))) { "EXPORT_PUBLICATION_UNVERIFIED" }
                ready(batchId)
                check(dao.published(row.id,published.toString(),if(batch.mode=="COPY") "COPIED" else "SOURCE_RETAINED",
                    if(batch.mode=="COPY") null else "PRIVATE_SOURCE_REMOVAL_NOT_ACCEPTED")==1)
                handled++
                if(batch.mode=="MOVE") { dao.setState(batchId,"PAUSED");break }
            }
            if(dao.next(batchId)==null && dao.batch(batchId)?.state=="RUNNING") dao.setState(batchId,"FINISHED")
        } catch(cancelled: CancellationException) {
            withContext(NonCancellable) { dao.setState(batchId,"PAUSED") }
            throw cancelled
        } catch(failure: Exception) {
            val row=dao.next(batchId)
            if(row!=null) {
                if(row.state=="VERIFIED") dao.pausedItem(row.id,"EXPORT_RETRY_REQUIRED")
                else if(row.state in setOf("RESERVED","COPYING")) dao.pausedItem(row.id,"EXPORT_WRITE_OR_PERMISSION")
            }
            dao.reconcileCreating(batchId)
            dao.setState(batchId,"PAUSED")
            throw IOException("EXPORT_PAUSED",failure)
        }
        handled
    }
    private class ExportPaused: CancellationException("Export paused")
}
