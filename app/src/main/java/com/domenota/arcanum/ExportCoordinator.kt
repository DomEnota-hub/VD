package com.domenota.arcanum

import android.content.Context
import android.net.Uri
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Serialized, resumable copy/publication and explicit verified MOVE.
 * Recovery never guesses the outcome of create/rename and never deletes staging. */
internal class ExportCoordinator(context: Context,private val db: CatalogDatabase,
    private val authorized: () -> Boolean) {
    private val app=context.applicationContext
    private val files=PrivateFileStore(app)
    var onProgress: (ImportProgress?)->Unit = {}
    private fun phase(row:ExportItemEntity,label:String,bytes:Long=0,total:Long?=null,rate:Long?=null) {
        onProgress(ImportProgress(row.batchId,row.id,bytes,total,label,rate))
    }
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
        var handled=0
        try {
            val folder=withContext(Dispatchers.IO) { SafExportFolder(app,Uri.parse(batch.treeUri)) }
            val removal=PrivateRemovalCoordinator(app,db,authorized)
            while(handled<maxItems) {
                ready(batchId)
                if(batch.mode=="MOVE") {
                    if(!TransferAcceptance.PRIVATE_SOURCE_REMOVAL) {
                        dao.setState(batchId,"PAUSED");break
                    }
                    val retained=dao.nextRetained(batchId)
                    if(retained!=null) {
                        val size=requireNotNull(retained.verifiedSize)
                        phase(retained,"REMOVING",total=size)
                        val sha=requireNotNull(retained.verifiedSha256)
                        val target=folder.target(Uri.parse(requireNotNull(retained.destinationUri)),size) {
                            if(!authorized()) throw ExportPaused()
                        }
                        check(target.verify(size,sha)) { "EXPORT_PUBLICATION_UNVERIFIED" }
                        ready(batchId)
                        removal.completeExportLocked(retained.id) { target.verify(size,sha) }
                        handled++
                        onProgress(null)
                        continue
                    }
                }
                var row=dao.next(batchId) ?: break
                val media=requireNotNull(db.mediaDao().find(row.mediaId))
                check(media.trashedAt==null && media.sha256!=null) { "EXPORT_SOURCE_UNAVAILABLE" }
                if(row.state=="QUEUED") {
                    val parent=withContext(Dispatchers.IO) {
                        ready(batchId)
                        when(batch.layout) {
                            "FLAT" -> folder.root
                            "KIND" -> folder.subfolder(when(media.kind) { "IMAGE" -> "Фото"; "VIDEO" -> "Видео"; else -> "PDF" })
                            "CATEGORY" -> folder.subfolder(db.organizationDao().materialMetadata(media).category.ifBlank { "Без категории" })
                            "COLLECTION" -> folder.subfolder(db.relationsDao().materialCollections(media.id).firstOrNull()?.name ?: "Без коллекции")
                            "SERIES" -> {
                                val series=db.relationsDao().materialCollections(media.id).firstOrNull {it.kind=="SERIES"}
                                if(series==null)folder.subfolder("Без цикла") else {
                                    val member=db.relationsDao().memberships(media.id).firstOrNull {it.collectionId==series.id}
                                    val seriesFolder=folder.subfolder(series.name)
                                    if(series.cycleLayout=="SEQUENCE")seriesFolder else
                                        folder.subfolder(member?.season?.let {"Сезон $it"} ?: "Без сезона",seriesFolder)
                                }
                            }
                            else -> error("EXPORT_LAYOUT_UNSUPPORTED")
                        }
                    }
                    ready(batchId)
                    if(batch.conflictPolicy=="SKIP" && withContext(Dispatchers.IO){folder.conflict(parent,row.name)!=null}) {
                        check(dao.skip(row.id)==1);handled++;continue
                    }
                    // Commit intent before reserving a document, never replay unknown create.
                    check(dao.beginCreate(row.id)==1)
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
                    phase(row,"SOURCE_CHECK",total=media.sizeBytes)
                    var firstBytes:Long?=null
                    var firstTime=android.os.SystemClock.elapsedRealtime()
                    var lastReport:Long?=null
                    var lastVerificationReport:Long?=null
                    val receipt=files.copyToNewExportObserved(media.storageName,media.sizeBytes,requireNotNull(media.sha256),target,
                        isAuthorized=authorized,onProgress={ bytes ->
                            ready(batchId);dao.progress(row.id,bytes)
                            val now=android.os.SystemClock.elapsedRealtime()
                            if(firstBytes==null){firstBytes=bytes;firstTime=now}
                            if(lastReport==null || now-requireNotNull(lastReport)>=250L || bytes==media.sizeBytes) {
                                phase(row,"COPYING",bytes,media.sizeBytes,transferRate(bytes-requireNotNull(firstBytes),now-firstTime))
                                lastReport=now
                            }
                        },onVerification={done,total->
                            ready(batchId)
                            val now=android.os.SystemClock.elapsedRealtime()
                            if(lastVerificationReport==null || now-requireNotNull(lastVerificationReport)>=250L || done==total) {
                                phase(row,"VERIFYING",done,total);lastVerificationReport=now
                            }
                        })
                    ready(batchId)
                    check(dao.verified(row.id,receipt.sizeBytes,receipt.sha256)==1)
                    row=requireNotNull(dao.item(row.id))
                }
                ready(batchId)
                phase(row,"PUBLICATION_CHECK",total=media.sizeBytes)
                check(target.verify(requireNotNull(row.verifiedSize),requireNotNull(row.verifiedSha256))) { "EXPORT_READBACK_FAILED" }
                ready(batchId)
                val parent=withContext(Dispatchers.IO){folder.parent(uri)}
                val conflict=withContext(Dispatchers.IO){folder.conflict(parent,row.name)}
                if(conflict!=null && batch.conflictPolicy=="SKIP") {
                    // A name may have appeared while copying. Retain the verified stage and source.
                    check(dao.skip(row.id)==1);handled++;continue
                }
                val replace=conflict!=null && batch.conflictPolicy=="REPLACE_BACKUP"
                val finalName=if(replace)row.name else withContext(Dispatchers.IO){folder.availableName(parent,row.name)}
                check(dao.beginPublish(row.id,finalName)==1)
                ready(batchId)
                if(replace) {
                    check(TransferAcceptance.PRIVATE_SOURCE_REMOVAL) {"EXPORT_REPLACE_NOT_ENABLED"}
                    val backup=withContext(Dispatchers.IO){folder.preserveConflict(requireNotNull(conflict))}
                    check(dao.recordBackup(row.id,backup.toString())==1)
                    ready(batchId)
                }
                check(withContext(Dispatchers.IO){folder.conflict(parent,finalName)==null}) {"EXPORT_NAME_CHANGED"}
                val published=withContext(Dispatchers.IO) { folder.publish(uri,finalName) }
                check(withContext(Dispatchers.IO){folder.inspect(published).name==finalName}) {"EXPORT_NAME_CHANGED"}
                // Rename may change document ID; always read the returned object again.
                val final=folder.target(published,media.sizeBytes) { if(!authorized()) throw ExportPaused() }
                check(final.verify(media.sizeBytes,requireNotNull(media.sha256))) { "EXPORT_PUBLICATION_UNVERIFIED" }
                ready(batchId)
                check(dao.published(row.id,published.toString(),if(batch.mode=="COPY") "COPIED" else "SOURCE_RETAINED",
                    if(batch.mode=="COPY") null else "PRIVATE_SOURCE_REMOVAL_PENDING")==1)
                phase(row,"VERIFIED",media.sizeBytes,media.sizeBytes)
                if(batch.mode=="COPY") handled++
                onProgress(null)
            }
            if(dao.next(batchId)==null && (batch.mode!="MOVE" || dao.nextRetained(batchId)==null) &&
                dao.batch(batchId)?.state=="RUNNING")
                dao.setState(batchId,if(dao.reviewCount(batchId)>0)"REVIEW_REQUIRED" else "FINISHED")
        } catch(cancelled: CancellationException) {
            withContext(NonCancellable) { dao.pauseRunning(batchId) }
            throw cancelled
        } catch(failure: Exception) {
            val row=dao.next(batchId)
            if(row!=null) {
                if(row.state=="VERIFIED") dao.pausedItem(row.id,"EXPORT_RETRY_REQUIRED")
                else if(row.state in setOf("RESERVED","COPYING")) dao.pausedItem(row.id,"EXPORT_WRITE_OR_PERMISSION")
            }
            dao.reconcileCreating(batchId)
            dao.pauseRunning(batchId)
            throw IOException("EXPORT_PAUSED",failure)
        }finally {onProgress(null)}
        handled
    }
    private class ExportPaused: CancellationException("Export paused")
}
