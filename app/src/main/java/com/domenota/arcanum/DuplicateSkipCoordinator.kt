package com.domenota.arcanum

import android.net.Uri
import com.domenota.arcanum.database.*
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** The external original is never touched by this decision. */
internal class DuplicateSkipCoordinator(private val catalog: CatalogDatabase,private val files: PrivateFileStore,
    private val authorized: ()->Boolean) {
    suspend fun skip(expected: ImportItemEntity)=TransferCoordinator.consumer.withLock {
        requireCatalogAccess(authorized);check(TransferAcceptance.PRIVATE_SOURCE_REMOVAL)
        val dao=catalog.importDao()
        val row=requireNotNull(dao.item(expected.id))
        check(row==expected && row.state in setOf("DUPLICATE_PENDING","DUPLICATE_SKIPPING"))
        check(row.errorCode in setOf("DUPLICATE_ACTIVE","DUPLICATE_IN_TRASH"))
        check(dao.findMedia(row.id)==null && dao.batch(row.batchId)?.runState=="READY")
        val size=requireNotNull(row.verifiedSize);val sha=requireNotNull(row.verifiedSha256)
        var after: String?=null
        var verified=false
        while(true) {
            requireCatalogAccess(authorized)
            val candidate=dao.nextDuplicateCandidate(sha,size,row.id,after) ?: break
            after=candidate.id
            if(candidate.storageName!="${candidate.id}.bin")continue
            val match=try {files.verifyStorageName(candidate.storageName,size,sha)}
            catch(c: CancellationException){throw c}catch(_: Exception){false}
            if(match){verified=true;break}
        }
        check(verified) {"DUPLICATE_NO_VERIFIED_COPY"}
        val path=withContext(Dispatchers.IO){files.fileByStorageName("${row.id}.bin")}
        val exists=withContext(Dispatchers.IO){!Files.notExists(path.toPath(),NOFOLLOW_LINKS)}
        if(exists)check(files.verifyPublished(row.id,size,sha)) {"DUPLICATE_BYTES_CHANGED"}
        else check(row.state=="DUPLICATE_SKIPPING") {"DUPLICATE_COPY_MISSING"}
        requireCatalogAccess(authorized)
        if(row.state=="DUPLICATE_PENDING")check(dao.beginDuplicateSkip(row.id)==1)
        requireCatalogAccess(authorized);check(files.remove(Uri.fromFile(path).toString()))
        requireCatalogAccess(authorized);check(dao.finishDuplicateSkip(row.id)==1)
    }
}
