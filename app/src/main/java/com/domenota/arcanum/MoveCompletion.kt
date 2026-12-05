package com.domenota.arcanum

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.domenota.arcanum.database.CatalogDatabase
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.database.SourceRemovalOutcome
import com.domenota.arcanum.database.SourceRemovalProof
import com.domenota.arcanum.database.SourceRemovalRoute
import com.domenota.arcanum.storage.PrivateFileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** An exact provider item and fresh revision, never guessed from a file name. */
internal data class MoveSourceRevision(val identity: String, val size: Long, val mime: String,
    val generationModified: Long? = null, val generationAdded: Long? = null)

internal interface MoveSourceReader {
    val route: SourceRemovalRoute
    suspend fun revision(uri: String): MoveSourceRevision
    suspend fun hash(uri: String, expectedSize: Long, checkAccess: () -> Unit): String
}

/**
 * First concrete Android routes. No broad storage/write permission or raw-path delete.
 * MediaStore 30+: exact mounted external image/video item.
 * SAF: local ExternalStorageProvider document, exact persisted READ+WRITE and delete flag.
 * No cloud/unknown provider or guessed URI fallback.
 * No production call site until provider/device acceptance.
 */
internal class AndroidMoveSources(context: Context, override val route: SourceRemovalRoute) : MoveSourceReader {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    private fun document(uri: Uri): String {
        require(uri.scheme == "content" && uri.authority == "com.android.externalstorage.documents" &&
            DocumentsContract.isDocumentUri(app, uri) && uri.pathSegments.size == 2 &&
            uri.pathSegments[0] == "document" && uri.query == null && uri.fragment == null)
        require(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission })
        require(app.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        return DocumentsContract.getDocumentId(uri)
    }

    fun hasDocumentWrite(uri:String):Boolean {
        if(route!=SourceRemovalRoute.DOCUMENT)return false
        return try {document(Uri.parse(uri));true}catch(_:Exception){false}
    }

    @RequiresApi(30)
    private fun media(uri: Uri): Pair<String, Long> {
        require(uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY &&
            uri.query == null && uri.fragment == null)
        val p = uri.pathSegments
        require(p.size == 4 && p[1] in setOf("images", "video") && p[2] == "media")
        val id = requireNotNull(p[3].toLongOrNull())
        require(id >= 0L && p[0] in MediaStore.getExternalVolumeNames(app))
        return p[0] to id
    }

    // Keep platform-specific calls behind a compiler/lint-visible API guard.
    @RequiresApi(Build.VERSION_CODES.R)
    private fun mediaRevision(target: Uri): MoveSourceRevision {
        val (volume, id) = media(target)
        val version = MediaStore.getVersion(app, volume)
        val cols = arrayOf("_id", "_size", "mime_type", "generation_modified",
            "generation_added", "is_pending", "is_trashed")
        return resolver.query(target, cols, null, null, null)?.use { c ->
            check(c.moveToFirst() && (0..6).none { c.isNull(it) } && c.getLong(0) == id) { "SOURCE_IDENTITY_UNAVAILABLE" }
            check(c.getInt(5) == 0 && c.getInt(6) == 0)
            val value = MoveSourceRevision("media:$volume:$version:$id:${c.getLong(3)}:${c.getLong(4)}",
                c.getLong(1), c.getString(2), c.getLong(3), c.getLong(4))
            check(value.size >= 0L && !c.moveToNext())
            check(MediaStore.getVersion(app, volume) == version)
            value
        } ?: throw IOException("SOURCE_IDENTITY_UNAVAILABLE")
    }

    override suspend fun revision(uri: String): MoveSourceRevision = withContext(Dispatchers.IO) {
        val target = Uri.parse(uri)
        when (route) {
            SourceRemovalRoute.MEDIASTORE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    mediaRevision(target)
                } else {
                    throw IOException("SOURCE_REMOVAL_API_UNSUPPORTED")
                }
            }
            SourceRemovalRoute.DOCUMENT -> {
                val id = document(target)
                val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_FLAGS)
                resolver.query(target, cols, null, null, null)?.use { c ->
                    check(c.moveToFirst() && (0..4).none { c.isNull(it) } && c.getString(0) == id)
                    check(c.getInt(4) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0)
                    val modified = c.getLong(3)
                    check(modified > 0L)
                    val value = MoveSourceRevision("document:${target.authority}:$id:$modified",
                        c.getLong(1), c.getString(2))
                    check(value.size >= 0L && !c.moveToNext())
                    value
                } ?: throw IOException("SOURCE_IDENTITY_UNAVAILABLE")
            }
        }
    }

    override suspend fun hash(uri: String, expectedSize: Long, checkAccess: () -> Unit): String =
        withContext(Dispatchers.IO) {
            require(expectedSize >= 0L)
            val coroutine = currentCoroutineContext()
            checkAccess()
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            // Redacted MediaStore bytes cannot prove that the original is safe to remove.
            val raw = if (route == SourceRemovalRoute.MEDIASTORE && Build.VERSION.SDK_INT >= 29)
                MediaStore.setRequireOriginal(Uri.parse(uri)) else Uri.parse(uri)
            val stream = resolver.openInputStream(raw) ?: throw IOException("SOURCE_UNAVAILABLE")
            stream.use {
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    coroutine.ensureActive()
                    checkAccess()
                    val n = it.read(buffer)
                    if (n < 0) break
                    if (n == 0) continue
                    size = Math.addExact(size, n.toLong())
                    if (size > expectedSize) throw IOException("SOURCE_CHANGED")
                    digest.update(buffer, 0, n)
                }
            }
            checkAccess()
            if (size != expectedSize) throw IOException("SOURCE_CHANGED")
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }

    @RequiresApi(30)
    internal fun systemDeleteRequest(uri: String): PendingIntent {
        require(route == SourceRemovalRoute.MEDIASTORE)
        val exact = Uri.parse(uri)
        media(exact)
        // The OS executes deletion after consent. Never call resolver.delete afterwards.
        return MediaStore.createDeleteRequest(resolver, listOf(exact))
    }

    @RequiresApi(30)
    internal fun systemWriteRequest(uri: String): PendingIntent = systemWriteRequest(listOf(uri))

    @RequiresApi(30)
    internal fun systemWriteRequest(uris: List<String>): PendingIntent {
        require(route == SourceRemovalRoute.MEDIASTORE && uris.size in 1..500 && uris.distinct().size == uris.size)
        val exact = uris.map { Uri.parse(it).also { target -> media(target) } }
        return MediaStore.createWriteRequest(resolver, exact)
    }

    @RequiresApi(30)
    internal suspend fun deleteFreshMedia(uri: String, expected: MoveSourceRevision,
        checkAccess: () -> Unit): Boolean = withContext(Dispatchers.IO) {
        require(route == SourceRemovalRoute.MEDIASTORE)
        val exact = Uri.parse(uri); media(exact)
        check(app.checkUriPermission(exact, android.os.Process.myPid(), android.os.Process.myUid(),
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
        check(revision(uri) == expected)
        val modified = requireNotNull(expected.generationModified)
        val added = requireNotNull(expected.generationAdded)
        currentCoroutineContext().ensureActive(); checkAccess()
        // Conditional selection prevents deleting a row with a changed generation.
        // This is not an atomic filesystem rename or a general provider guarantee.
        resolver.delete(exact, "generation_modified=? AND generation_added=? AND _size=? AND mime_type=? AND is_pending=0 AND is_trashed=0",
            arrayOf(modified.toString(),added.toString(),expected.size.toString(),expected.mime)) == 1
    }

    internal suspend fun deleteWritableDocument(uri: String, expected: MoveSourceRevision,
                                                 checkAccess: () -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            require(route == SourceRemovalRoute.DOCUMENT)
            val exact = Uri.parse(uri)
            check(revision(uri) == expected)
            document(exact)
            currentCoroutineContext().ensureActive()
            checkAccess()
            // This is the documented provider result; false/exception never means success.
            DocumentsContract.deleteDocument(resolver, exact)
        }
}

internal data class PreparedMove(val attemptId: String, val item: ImportItemEntity,
                                 val proof: SourceRemovalProof, val revision: MoveSourceRevision)
internal data class PreparedMediaStoreMove(val prepared: PreparedMove, val request: PendingIntent)
internal data class PreparedMediaStoreWrite(val prepared: PreparedMove, val request: PendingIntent)
internal data class PreparedMediaStoreBatch(val prepared: List<PreparedMove>, val request: PendingIntent)

/**
 * Explicit foreground completion boundary, not the background copy permit.
 * Durable intent precedes handing the request to Android.
 * Never repeat unknown outcomes. Pending request/result ownership must be
 * attached to a memory-only Activity owner before activation.
 */
internal class MoveCompletion(private val db: CatalogDatabase, private val files: PrivateFileStore,
                              private val authorized: () -> Boolean,
                              private val removalEnabled: () -> Boolean = { false },
                              private val diagnostics: DiagnosticJournal? = null) {
    private fun access() { if (!authorized()) throw ImportAccessDenied() }
    private fun proofFailure(batch: String, failure: Exception,ordinal:Int?=null) {
        // Map known codes only; never persist provider messages, names or URIs.
        val event = when {
            failure is SecurityException -> DiagnosticEvent.MOVE_PERMISSION_DENIED
            failure.message == "PRIVATE_FILE_UNVERIFIED" -> DiagnosticEvent.MOVE_PRIVATE_UNVERIFIED
            failure.message == "SOURCE_CHANGED" -> DiagnosticEvent.MOVE_SOURCE_CHANGED
            failure.message == "SOURCE_METADATA_INVALID" -> DiagnosticEvent.MOVE_SOURCE_METADATA_INVALID
            failure.message == "SOURCE_IDENTITY_UNAVAILABLE" -> DiagnosticEvent.MOVE_SOURCE_IDENTITY_UNAVAILABLE
            else -> DiagnosticEvent.MOVE_PROOF_FAILED
        }
        diagnostics?.record(DiagnosticArea.MOVE,event,batch,value=ordinal?.toLong())
    }

    private suspend fun prepareLocked(itemId: String, source: MoveSourceReader): PreparedMove {
        access()
        val row = requireNotNull(db.importDao().item(itemId))
        val batch = requireNotNull(db.importDao().batch(row.batchId))
        check(batch.mode == "MOVE" && batch.runState == "READY")
        check(row.state == "SOURCE_RETAINED" && row.errorCode == "SOURCE_DELETE_NOT_ENABLED")
        check(db.sourceRemovalDao().forItem(itemId) == null)
        val media = requireNotNull(db.mediaDao().find(row.id))
        val size = requireNotNull(row.verifiedSize)
        val sha = requireNotNull(row.verifiedSha256)
        check(media.trashedAt == null && media.storageName == "${row.id}.bin" &&
            media.sizeBytes == size && media.sha256 == sha && media.kind == row.kind)
        check(files.verifyStorageName(media.storageName, size, sha)) { "PRIVATE_FILE_UNVERIFIED" }
        access()
        val before = source.revision(row.sourceUri)
        check(before.size == size && before.mime.equals(row.mimeType, ignoreCase = true)) { "SOURCE_METADATA_INVALID" }
        check(source.hash(row.sourceUri, size, ::access) == sha) { "SOURCE_CHANGED" }
        check(source.revision(row.sourceUri) == before) { "SOURCE_CHANGED" }
        access()
        val proof = SourceRemovalProof(row.sourceUri, before.identity, source.route, size, sha,
            media.storageName, size, sha)
        val id = UUID.randomUUID().toString()
        db.sourceRemovalDao().recordIntent(id, itemId, proof, System.currentTimeMillis())
        access()
        return PreparedMove(id, row, proof, before)
    }

    private suspend fun recheckPrepared(prepared: PreparedMove) {
        access()
        check(db.importDao().item(prepared.item.id) == prepared.item) { "MOVE_ITEM_CHANGED" }
        val batch=requireNotNull(db.importDao().batch(prepared.item.batchId))
        check(batch.mode=="MOVE" && batch.runState=="READY")
        val media=requireNotNull(db.mediaDao().find(prepared.item.id))
        check(media.trashedAt==null && media.storageName==prepared.proof.privateStorageName &&
            media.sizeBytes==prepared.proof.privateSize && media.sha256==prepared.proof.privateSha256)
        access()
    }

    /** Testable preparation against an actual private file and a source reader. No deletion. */
    internal suspend fun prepare(itemId: String, source: MoveSourceReader): PreparedMove =
        TransferCoordinator.consumer.withLock { prepareLocked(itemId, source) }

    @RequiresApi(30)
    suspend fun prepareMediaStore(itemId: String, source: AndroidMoveSources): PreparedMediaStoreMove =
        TransferCoordinator.consumer.withLock {
            access(); check(removalEnabled()) { "MOVE_NOT_ENABLED" }
            require(source.route == SourceRemovalRoute.MEDIASTORE)
            val prepared = prepareLocked(itemId, source)
            try {
                check(source.revision(prepared.item.sourceUri) == prepared.revision)
                access()
                PreparedMediaStoreMove(prepared, source.systemDeleteRequest(prepared.item.sourceUri))
            } catch (c: CancellationException) { throw c }
            catch (e: Exception) {
                // No request handed to the owner; never blindly repeat a journal.
                finishLocked(prepared, SourceRemovalOutcome.INDETERMINATE)
                throw e
            }
        }

    /** Foreground UI route: obtain write consent first, then recheck bytes before deleting. */
    @RequiresApi(30)
    suspend fun prepareMediaStoreWrite(itemId: String, source: AndroidMoveSources): PreparedMediaStoreWrite =
        TransferCoordinator.consumer.withLock {
            access(); check(removalEnabled()) { "MOVE_NOT_ENABLED" }
            require(source.route == SourceRemovalRoute.MEDIASTORE)
            val prepared=prepareLocked(itemId,source)
            try { access(); PreparedMediaStoreWrite(prepared,source.systemWriteRequest(prepared.item.sourceUri)) }
            catch(c: CancellationException) { throw c }
            catch(e: Exception) { finishLocked(prepared,SourceRemovalOutcome.INDETERMINATE);throw e }
        }

    /** Same per-item durable proof; one Android write grant for a bounded exact batch. */
    @RequiresApi(30)
    suspend fun prepareMediaStoreBatch(batchId: String, source: AndroidMoveSources, onProgress: (Int,Int)->Unit={_,_->}): PreparedMediaStoreBatch =
        TransferCoordinator.consumer.withLock {
            access(); check(removalEnabled()) { "MOVE_NOT_ENABLED" }
            require(source.route == SourceRemovalRoute.MEDIASTORE)
            val rows = db.importDao().mediaMoveCandidates(batchId,500)
            diagnostics?.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_CANDIDATES,batchId,rows.size.toLong())
            val prepared = mutableListOf<PreparedMove>()
            try {
                onProgress(0,rows.size)
                for ((index,row) in rows.withIndex()) {
                    access()
                    try { prepared += prepareLocked(row.id,source) }
                    catch (c: CancellationException) { throw c }
                    catch (e: Exception) { proofFailure(batchId,e,row.ordinal) /* Unverified source stays untouched. */ }
                    onProgress(index+1,rows.size)
                }
                diagnostics?.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_PREPARED,batchId,prepared.size.toLong(),rows.size.toLong())
                check(prepared.isNotEmpty()) { "NO_VERIFIED_SOURCE" }
                access()
                PreparedMediaStoreBatch(prepared.toList(),source.systemWriteRequest(prepared.map { it.item.sourceUri }))
            } catch (c: CancellationException) { throw c }
            catch (e: Exception) {
                for (entry in prepared) finishLocked(entry,SourceRemovalOutcome.INDETERMINATE)
                throw e
            }
        }

    @RequiresApi(30)
    suspend fun finishMediaStoreWriteResult(prepared: PreparedMove,result: Int,source: AndroidMoveSources): Boolean =
        TransferCoordinator.consumer.withLock {
            access();check(removalEnabled()) { "MOVE_NOT_ENABLED" }
            require(prepared.proof.route==SourceRemovalRoute.MEDIASTORE && source.route==SourceRemovalRoute.MEDIASTORE)
            val attempt=db.sourceRemovalDao().attempt(prepared.attemptId) ?: return@withLock false
            if(attempt.state!="REQUESTED") return@withLock false // Never repeat an EXECUTING/unknown side effect.
            if(result!=Activity.RESULT_OK) return@withLock finishLocked(prepared,
                if(result==Activity.RESULT_CANCELED) SourceRemovalOutcome.USER_DENIED else SourceRemovalOutcome.INDETERMINATE)
            try {
                check(files.verifyStorageName(attempt.storageName,attempt.verifiedSize,attempt.verifiedSha256))
                check(source.revision(prepared.item.sourceUri)==prepared.revision)
                check(source.hash(prepared.item.sourceUri,attempt.verifiedSize,::access)==attempt.verifiedSha256) { "SOURCE_CHANGED" }
                check(source.revision(prepared.item.sourceUri)==prepared.revision);access()
                recheckPrepared(prepared)
                check(db.sourceRemovalDao().markExecuting(attempt.id)==1)
                val removed=source.deleteFreshMedia(prepared.item.sourceUri,prepared.revision,::access)
                finishLocked(prepared,if(removed) SourceRemovalOutcome.REMOVED_VERIFIED else SourceRemovalOutcome.INDETERMINATE)
            } catch(c: CancellationException) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    db.sourceRemovalDao().recordOutcome(attempt.id,SourceRemovalOutcome.INDETERMINATE,System.currentTimeMillis())
                };throw c
            } catch(e: Exception) { proofFailure(prepared.item.batchId,e,prepared.item.ordinal);finishLocked(prepared,SourceRemovalOutcome.INDETERMINATE) }
        }

    /**
     * Caller must present explicit confirmation and obtain exact persisted WRITE
     * grant before invoking. No UI/worker call site yet. On failure retain all
     * private data; never replay an uncertain provider side effect.
     */
    suspend fun completeDocument(itemId: String, source: AndroidMoveSources): Boolean =
        TransferCoordinator.consumer.withLock { completeDocumentLocked(itemId,source) }

    /** Only exact persisted read/write grants; do not prompt or delete unsupported sources. */
    suspend fun completeDocumentBatch(batchId:String,source:AndroidMoveSources,onProgress:(Int,Int)->Unit={_,_->}):Pair<Int,Int> =
        TransferCoordinator.consumer.withLock {
            access();check(removalEnabled());require(source.route==SourceRemovalRoute.DOCUMENT)
            val rows=db.importDao().documentMoveCandidates(batchId,500)
            val eligible=rows.filter{source.hasDocumentWrite(it.sourceUri)}
            diagnostics?.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_CANDIDATES,batchId,rows.size.toLong())
            diagnostics?.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_PREPARED,batchId,eligible.size.toLong(),rows.size.toLong())
            if(eligible.size<rows.size)diagnostics?.record(DiagnosticArea.MOVE,DiagnosticEvent.MOVE_PERMISSION_DENIED,batchId,(rows.size-eligible.size).toLong())
            check(eligible.isNotEmpty()) {"DOCUMENT_WRITE_REQUIRED"}
            var removed=0
            onProgress(0,eligible.size)
            for((index,row) in eligible.withIndex()) {
                access()
                try {if(completeDocumentLocked(row.id,source))removed++}
                catch(c:CancellationException){throw c}
                catch(e:Exception){ proofFailure(batchId,e,row.ordinal) /* Keep both copies on an unverified source. */ }
                onProgress(index+1,eligible.size)
            }
            removed to rows.size
        }

    private suspend fun completeDocumentLocked(itemId:String,source:AndroidMoveSources):Boolean {
        access();check(removalEnabled()) {"MOVE_NOT_ENABLED"}
        require(source.route==SourceRemovalRoute.DOCUMENT)
        val prepared=prepareLocked(itemId,source)
        recheckPrepared(prepared)
        check(db.sourceRemovalDao().markExecuting(prepared.attemptId)==1)
        val observed=try {
            if(source.deleteWritableDocument(prepared.item.sourceUri,prepared.revision,::access))
                SourceRemovalOutcome.REMOVED_VERIFIED else SourceRemovalOutcome.INDETERMINATE
        }catch(c:CancellationException){
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                db.sourceRemovalDao().recordOutcome(prepared.attemptId,SourceRemovalOutcome.INDETERMINATE,System.currentTimeMillis())
            };throw c
        }catch(_:Exception){SourceRemovalOutcome.INDETERMINATE}
        return finishLocked(prepared,observed)
    }

    /**
     * Called ONLY by the live, correlated OS ActivityResult owner, after
     * foreground authorization. RESULT_OK is the platform completion signal;
     * a missing row or revoked READ grant alone is not proof.
     */
    suspend fun finishMediaStoreResult(prepared: PreparedMove, resultCode: Int): Boolean {
        require(prepared.proof.route == SourceRemovalRoute.MEDIASTORE)
        val observed = when (resultCode) {
            Activity.RESULT_OK -> SourceRemovalOutcome.REMOVED_VERIFIED
            Activity.RESULT_CANCELED -> SourceRemovalOutcome.USER_DENIED
            else -> SourceRemovalOutcome.INDETERMINATE
        }
        return finish(prepared, observed)
    }

    internal suspend fun finish(prepared: PreparedMove, observed: SourceRemovalOutcome): Boolean =
        TransferCoordinator.consumer.withLock { finishLocked(prepared, observed) }

    private suspend fun finishLocked(prepared: PreparedMove, observed: SourceRemovalOutcome): Boolean {
        access()
        val attempt = db.sourceRemovalDao().attempt(prepared.attemptId) ?: return false
        if (attempt.state !in setOf("REQUESTED", "EXECUTING") || attempt.itemId != prepared.item.id ||
            attempt.sourceUri != prepared.proof.sourceUri ||
            attempt.sourceIdentity != prepared.proof.sourceIdentity ||
            attempt.route != prepared.proof.route.name ||
            attempt.storageName != prepared.proof.privateStorageName ||
            attempt.verifiedSize != prepared.proof.privateSize ||
            attempt.verifiedSha256 != prepared.proof.privateSha256) return false
        val valid = if (observed == SourceRemovalOutcome.REMOVED_VERIFIED) {
            try { files.verifyStorageName(attempt.storageName, attempt.verifiedSize, attempt.verifiedSha256) }
            catch (c: CancellationException) { throw c }
            catch (_: Exception) { false }
        } else true
        access()
        val outcome = if (valid) observed else SourceRemovalOutcome.INDETERMINATE
        return try {
            val recorded = db.sourceRemovalDao().finishMoveAttempt(prepared.attemptId,
                outcome, System.currentTimeMillis())
            recorded && outcome == SourceRemovalOutcome.REMOVED_VERIFIED
        } catch (c: CancellationException) { throw c }
        catch (_: Exception) {
            access()
            db.sourceRemovalDao().finishMoveAttempt(prepared.attemptId,
                SourceRemovalOutcome.INDETERMINATE, System.currentTimeMillis())
            false
        }
    }
}
