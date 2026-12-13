package com.domenota.arcanum

import android.os.SystemClock
import com.domenota.arcanum.database.ImportDao
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.database.ImportMode
import com.domenota.arcanum.database.MediaEntity
import com.domenota.arcanum.storage.InsufficientStorageException
import com.domenota.arcanum.storage.PrivateFileStore
import com.domenota.arcanum.storage.StagingConflictException
import com.domenota.arcanum.storage.VerifiedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileNotFoundException
import java.io.IOException

/** This interface deliberately has no delete operation. */
internal interface ImportFileAccess {
    suspend fun copy(row: ImportItemEntity, progress: suspend (Long) -> Unit): VerifiedFile
    suspend fun copyObserved(row:ImportItemEntity,progress:suspend (Long)->Unit,
        verification:suspend (Long,Long)->Unit):VerifiedFile = copy(row,progress)
    suspend fun verify(row: ImportItemEntity): Boolean
    suspend fun verifyCandidate(media: MediaEntity): Boolean
}

internal class PrivateImportFiles(private val store: PrivateFileStore,
    private val sourceUri: (ImportItemEntity)->String = {it.sourceUri}) : ImportFileAccess {
    override suspend fun copy(row: ImportItemEntity, progress: suspend (Long) -> Unit): VerifiedFile =
        store.importUri(row.id, sourceUri(row), row.expectedSize, progress)

    override suspend fun copyObserved(row:ImportItemEntity,progress:suspend (Long)->Unit,
        verification:suspend (Long,Long)->Unit):VerifiedFile =
        store.importUriObserved(row.id,sourceUri(row),row.expectedSize,progress,verification)

    override suspend fun verify(row: ImportItemEntity): Boolean =
        store.verifyPublished(row.id, requireNotNull(row.verifiedSize), requireNotNull(row.verifiedSha256))

    override suspend fun verifyCandidate(media: MediaEntity): Boolean =
        store.verifyStorageName(media.storageName, media.sizeBytes, requireNotNull(media.sha256))
}

internal data class ImportProgress(val batchId: String, val itemId: String, val copiedBytes: Long,
                                  val expectedBytes: Long?, val phase: String,
                                  val bytesPerSecond: Long?=null, val durationMs:Long?=null)
internal class ImportAccessDenied : CancellationException("Import access is no longer authorized")
private class BatchPaused : Exception()

/**
 * A bounded, sequential consumer for the single app process. The future worker
 * must use this coordinator, not call DAO state transitions independently.
 * No external deletion; MOVE is explicitly reported as SOURCE_RETAINED here.
 * Authorization is supplied by the actual gate, never inferred from URI access.
 */
internal class TransferCoordinator(
    private val dao: ImportDao,
    private val files: ImportFileAccess,
    private val isAuthorized: () -> Boolean,
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
    private val wallNow: () -> Long = System::currentTimeMillis
) {
    private val mutableProgress = MutableStateFlow<ImportProgress?>(null)
    val progress = mutableProgress.asStateFlow()
    var onItemFailure:((String,Long)->Unit)?=null
    private fun recordItemFailure(batch:String,reason:String){runCatching{onItemFailure?.invoke(batch,importDiagnosticReason(reason))}}

    private suspend fun requireAccess() {
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
    }

    private suspend fun requireReady(row: ImportItemEntity) {
        requireAccess()
        if (dao.batch(row.batchId)?.runState != "READY") throw BatchPaused()
        requireAccess()
    }

    /**
     * Reconcile only under the process-wide consumer lock. A canceled operation
     * leaves its durable checkpoint for the next authorized drain. No busy loop:
     * callers choose a bounded amount of work and schedule the next drain.
     */
    suspend fun drain(batchId: String, maxItems: Int = 32, batchCopy: Boolean = false,
        onDuplicate: ((String)->Unit)? = null): Int = consumer.withLock {
        require(batchId.isNotBlank() && maxItems in 1..256)
        requireAccess()
        dao.recoverInterruptedCopies(batchId)
        var handled = 0
        try {
            while (handled < maxItems) {
                requireAccess()
                val committed = dao.nextCommitted(batchId)
                if (committed != null) {
                    recoverCommitted(committed)
                    handled++
                    continue
                }
                val next = dao.claimNext(batchId,batchCopy) ?: break
                process(next)
                handled++
                // The callback only reports an opaque item ID. Resolution happens
                // after releasing the consumer mutex; no recursive lock or deletion here.
                if (onDuplicate != null && dao.item(next.id)?.state == "DUPLICATE_PENDING") {
                    onDuplicate(next.id)
                    break
                }
            }
            handled
        } finally {
            mutableProgress.value = null
        }
    }

    /**
     * Prepared explicit, non-destructive resolution. Not wired to UI/runtime.
     * Authorization must come from a live foreground gate, not a background
     * import permit. Shares the same consumer lock as drain. No source open,
     * merge, overwrite, restore, remove or additional file copy.
     */
    suspend fun keepBothDuplicate(expected: ImportItemEntity,moveEligible:Boolean=false) = consumer.withLock {
        requireAccess()
        require(expected.state == "DUPLICATE_PENDING")
        check(dao.item(expected.id) == expected) { "Conflict changed; review again" }
        requireReady(expected)
        check(dao.findMedia(expected.id) == null) { "Incoming catalog ID already exists" }
        check(files.verify(expected)) { "Incoming private copy is not verified" }
        requireReady(expected)
        dao.commitKeepBoth(expected, wallNow(),moveEligible)
    }

    private suspend fun process(row: ImportItemEntity) {
        try {
            requireReady(row)
            // A new import ID must never republish bytes over an existing catalog item.
            check(dao.findMedia(row.id) == null) { "Catalog ID conflict before copy" }
            mutableProgress.value = ImportProgress(row.batchId, row.id, 0, row.expectedSize, "COPYING")
            val startedAt=elapsedNow()
            var lastCheck = startedAt
            var anchorBytes:Long?=null
            var anchorTime=lastCheck
            var verificationTime:Long?=null
            val verified = files.copyObserved(row,progress={ bytes ->
                requireAccess()
                val now = elapsedNow()
                if(anchorBytes==null){anchorBytes=bytes;anchorTime=now}
                if (now < lastCheck || now - lastCheck >= 250L) {
                    requireReady(row)
                    val rate=transferRate(bytes-requireNotNull(anchorBytes),now-anchorTime)
                    mutableProgress.value = ImportProgress(row.batchId, row.id, bytes, row.expectedSize, "COPYING",rate)
                    lastCheck = now
                }
            },verification={ bytes,total ->
                requireAccess()
                val now=elapsedNow()
                if(verificationTime==null){verificationTime=now;lastCheck=now;requireReady(row)
                    mutableProgress.value=ImportProgress(row.batchId,row.id,0,total,"VERIFYING")}
                if(now<lastCheck || now-lastCheck>=250L || bytes==total) {
                    requireReady(row)
                    mutableProgress.value=ImportProgress(row.batchId,row.id,bytes,total,"VERIFYING",transferRate(bytes,now-requireNotNull(verificationTime)))
                    lastCheck=now
                }
            })
            requireReady(row)
            mutableProgress.value = ImportProgress(row.batchId, row.id, verified.sizeBytes,
                row.expectedSize, "VERIFIED",durationMs=(elapsedNow()-startedAt).coerceAtLeast(0L))
            dao.markVerified(row.id, verified.sizeBytes, verified.sha256)
            requireReady(row)
            // Content match, not title/URI. A catalog hash is only a candidate;
            // verify the actual owned bytes before classifying it as a duplicate.
            if (detectDuplicate(row, verified)) return
            requireReady(row)
            dao.commitVerified(row.id, wallNow())
            requireReady(row)
            // Fresh copy has already been checked and fsynced by PrivateFileStore.
            finishCommitted(requireNotNull(dao.item(row.id)))
        } catch (_: BatchPaused) {
            // If commit already succeeded this is a no-op; resume reconciles it.
            dao.requeueInterrupted(row.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            requireAccess()
            val reason = when (failure) {
                is InsufficientStorageException -> "LOW_SPACE"
                is StagingConflictException -> "STAGING_SOURCE_CONFLICT"
                is SecurityException -> "SOURCE_PERMISSION"
                is FileNotFoundException -> "SOURCE_UNAVAILABLE"
                is IOException -> "COPY_OR_VERIFY_FAILED"
                else -> "IMPORT_STATE_ERROR"
            }
            if (failure is InsufficientStorageException) {
                dao.failForLowSpaceAndPause(row.id)
            } else if (dao.failBeforeCommit(row.id, reason) != 1) {
                // Commit may already have succeeded. Do not rewind or remove anything.
                if (dao.flagCommittedError(row.id, reason) != 1) throw failure
            }
            recordItemFailure(row.batchId,reason)
        } finally {
            mutableProgress.value = null
        }
    }

    private suspend fun detectDuplicate(row: ImportItemEntity, verified: VerifiedFile): Boolean {
        var afterId: String? = null
        var sawUnverifiedCandidate = false
        while (true) {
            requireReady(row)
            val candidate = dao.nextDuplicateCandidate(verified.sha256, verified.sizeBytes, row.id, afterId)
                ?: break
            afterId = candidate.id
            val matches = try {
                files.verifyCandidate(candidate)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            requireReady(row)
            if (matches) {
                // Both copies retained. No catalog merge or deletion until explicit conflict policy.
                val reason = if (candidate.trashedAt != null) "DUPLICATE_IN_TRASH" else "DUPLICATE_ACTIVE"
                check(dao.markDuplicatePending(row.id, reason) == 1)
                return true
            }
            sawUnverifiedCandidate = true
        }
        if (sawUnverifiedCandidate) {
            // Stale fingerprint or missing/corrupt private file must not masquerade as
            // a confirmed duplicate or silently replace the existing record.
            requireReady(row)
            check(dao.markDuplicatePending(row.id, "DUPLICATE_UNVERIFIED") == 1)
            return true
        }
        return false
    }

    private suspend fun recoverCommitted(row: ImportItemEntity) {
        try {
            requireReady(row)
            val media = dao.findMedia(row.id)
            val validCatalog = media != null && media.trashedAt == null &&
                media.storageName == "${row.id}.bin" &&
                media.sizeBytes == row.verifiedSize && media.sha256 == row.verifiedSha256
            val validFile = validCatalog && files.verify(row)
            requireReady(row)
            if (!validFile) {
                check(dao.flagCommittedError(row.id, "PRIVATE_FILE_UNVERIFIED") == 1)
                recordItemFailure(row.batchId,"PRIVATE_FILE_UNVERIFIED")
                return
            }
            finishCommitted(row)
        } catch (_: BatchPaused) {
            // A paused committed item remains durable, excluded from nextCommitted.
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            requireAccess()
            check(dao.flagCommittedError(row.id, "COMMITTED_CHECK_FAILED") == 1)
            recordItemFailure(row.batchId,"COMMITTED_CHECK_FAILED")
        }
    }

    private suspend fun finishCommitted(row: ImportItemEntity) {
        requireReady(row)
        val mode = ImportMode.valueOf(requireNotNull(dao.batch(row.batchId)).mode)
        requireAccess()
        val updated = when (mode) {
            ImportMode.COPY -> dao.finishCopy(row.id)
            ImportMode.MOVE -> dao.retainMoveSource(row.id, "SOURCE_DELETE_NOT_ENABLED")
        }
        check(updated == 1) { "Unexpected committed checkpoint" }
    }

    internal companion object {
        // Shared by import and the future foreground source-removal owner.
        // Never hold this mutex while waiting for an OS confirmation dialog.
        internal val consumer = Mutex()
    }
}

/** Measured byte delta only; do not count a resumed prefix as freshly copied. */
internal fun transferRate(bytes:Long,millis:Long):Long? =
    if(bytes<0 || millis<250L)null else (bytes.toDouble()*1000.0/millis).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong()

/** Stable codes only, never raw exception/provider strings. */
internal fun importDiagnosticReason(reason:String):Long=when(reason){
    "LOW_SPACE"->1L;"STAGING_SOURCE_CONFLICT"->2L;"SOURCE_PERMISSION"->3L;"SOURCE_UNAVAILABLE"->4L
    "COPY_OR_VERIFY_FAILED"->5L;"IMPORT_STATE_ERROR"->6L;"PRIVATE_FILE_UNVERIFIED"->7L;"COMMITTED_CHECK_FAILED"->8L
    else->0L
}
