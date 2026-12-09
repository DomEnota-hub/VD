package com.domenota.arcanum

import android.content.Context
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.PdfCatalogRewrite
import com.domenota.arcanum.database.PdfCatalogCopy
import com.domenota.arcanum.database.requireCatalogAccess
import com.domenota.arcanum.storage.PdfFileIdentity
import com.domenota.arcanum.storage.PdfReplacementJournal
import com.domenota.arcanum.storage.PdfReplacementRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Non-UI orchestration. The caller must retire the old viewer before commit.
 * Import, export, purge and source deletion share the same consumer lock. */
internal class PdfRewriteCoordinator(context:Context,private val catalog:CatalogDatabase,
    private val authorized:()->Boolean) {
    private val app=context.applicationContext
    suspend fun extract(plan:PdfPhysicalEditPlan,title:String)=withContext(Dispatchers.IO){
        TransferCoordinator.consumer.withLock {
            val job=currentCoroutineContext()
            fun access(){job.ensureActive();requireCatalogAccess(authorized)}
            access()
            val source=plan.sources().single()
            val row=requireNotNull(catalog.mediaDao().find(source.mediaId))
            check(row.sha256==source.sha256 && row.pageCount==source.pageCount && row.trashedAt==null)
            val newId=java.util.UUID.randomUUID().toString()
            PdfEditWorkspace(app,catalog,authorized).withVerifiedCandidate(plan,PdfBoxPageObjectWriter(app)){candidate,receipt->
                access()
                val map=(0 until source.pageCount).map{plan.newIndex(source.mediaId,it) ?: -1}
                val request=PdfCatalogCopy(source.mediaId,source.sha256,row.sizeBytes,source.pageCount,
                    newId,receipt.sha256,receipt.sizeBytes,map,title)
                check(catalog.mediaDao().find(newId)==null)
                val journal=PdfReplacementJournal(app)
                val record=PdfReplacementRecord(newId,null,PdfFileIdentity(receipt.sizeBytes,receipt.sha256))
                try{
                    journal.prepare(record,candidate,::access)
                    catalog.pdfRewriteDao().createCopy(request,System.currentTimeMillis(),authorized){
                        journal.install(record,::access)
                    }
                }finally{
                    withContext(NonCancellable+Dispatchers.IO){
                        val live=catalog.mediaDao().find(newId)
                        journal.recover { id->
                            check(id==newId){"PDF_COPY_CATALOG_CONFLICT"}
                            if(live==null)null else{
                                check(live.kind=="PDF" && live.trashedAt==null && live.storageName=="$id.bin" && live.sha256!=null)
                                PdfFileIdentity(live.sizeBytes,requireNotNull(live.sha256))
                            }
                        }
                    }
                }
                requireNotNull(catalog.mediaDao().find(newId)).also{check(it.sha256==receipt.sha256 && it.sizeBytes==receipt.sizeBytes)}
            }
        }
    }
    suspend fun replace(primaryId:String,plan:PdfPhysicalEditPlan,retireViewer:suspend()->Unit) =
        withContext(Dispatchers.IO) {
            TransferCoordinator.consumer.withLock {
                val job=currentCoroutineContext()
                fun access(){job.ensureActive();requireCatalogAccess(authorized)}
                access()
                val primary=plan.sources().single{it.mediaId==primaryId}
                val row=requireNotNull(catalog.mediaDao().find(primaryId))
                check(row.sha256==primary.sha256 && row.pageCount==primary.pageCount && row.trashedAt==null)
                val pageMap=(0 until primary.pageCount).map{plan.newIndex(primaryId,it) ?: -1}
                PdfEditWorkspace(app,catalog,authorized).withVerifiedCandidate(plan,PdfBoxPageObjectWriter(app)){candidate,receipt->
                    access()
                    val change=PdfCatalogRewrite(primaryId,primary.sha256,row.sizeBytes,primary.pageCount,
                        receipt.sha256,receipt.sizeBytes,receipt.pageCount,pageMap)
                    catalog.pdfRewriteDao().preflight(change,authorized)
                    retireViewer()
                    access()
                    val journal=PdfReplacementJournal(app)
                    val record=PdfReplacementRecord(primaryId,PdfFileIdentity(change.oldSize,change.oldSha),
                        PdfFileIdentity(change.newSize,change.newSha))
                    // Recovery also covers cancellation during prepare. Do not
                    // guess the commit outcome from coroutine return/exception.
                    var attempted=false
                    try {
                        attempted=true
                        journal.prepare(record,candidate,::access)
                        catalog.pdfRewriteDao().commit(change,System.currentTimeMillis(),authorized){
                            journal.install(record,::access)
                        }
                    } finally {
                        if(attempted)withContext(NonCancellable+Dispatchers.IO){
                            val live=catalog.mediaDao().find(primaryId)
                            journal.recover { id ->
                                check(id==primaryId){"PDF_REWRITE_CATALOG_CONFLICT"}
                                if(live==null)null else {
                                    check(live.kind=="PDF" && live.trashedAt==null && live.storageName=="$id.bin" && live.sha256!=null)
                                    PdfFileIdentity(live.sizeBytes,requireNotNull(live.sha256))
                                }
                            }
                        }
                    }
                    val result=requireNotNull(catalog.mediaDao().find(primaryId))
                    check(result.sha256==receipt.sha256 && result.sizeBytes==receipt.sizeBytes)
                    result
                }
            }
        }
}
