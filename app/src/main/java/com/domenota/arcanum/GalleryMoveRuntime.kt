package com.domenota.arcanum

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import com.domenota.arcanum.database.ImportAssignments
import com.domenota.arcanum.database.ImportMode
import com.domenota.arcanum.database.ImportSeriesPlan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ConfirmedGalleryImport(
    val sources: List<ImportSource>,
    val mode: ImportMode,
    val series: ImportSeriesPlan?,
    val policy: ImportDuplicatePolicy,
    val assignments: ImportAssignments,
)

internal enum class ImportStartMode { QUEUE, GALLERY, RESUME_GALLERY, PREPARE_MOVE, FINISH_MOVE }

internal sealed interface GalleryMove {
    val batchId: String
    val progress: MoveProgress
    data class Preparing(override val batchId: String, override val progress: MoveProgress) : GalleryMove
    data class Ready(override val batchId: String, val batch: PreparedMediaStoreBatch) : GalleryMove {
        override val progress get() = MoveProgress(batchId, "Ожидание разрешения Android", 0, batch.prepared.size, awaitingConsent = true)
    }
    data class Consent(override val batchId: String, val batch: PreparedMediaStoreBatch, val result: Int? = null) : GalleryMove {
        override val progress get() = MoveProgress(batchId,
            if (result == null) "Ожидание разрешения Android" else "Завершение переноса",
            0, batch.prepared.size, awaitingConsent = result == null)

        fun grantTo(command: Intent) {
            if (result != Activity.RESULT_OK) return
            // MediaStore's write grant follows the requesting Activity unless the exact
            // approved URIs and modes are transferred to the foreground Service.
            val uris = batch.prepared.map { Uri.parse(it.item.sourceUri) }
            require(uris.isNotEmpty() && uris.all { it.scheme == "content" && it.authority == "media" })
            command.clipData = ClipData.newRawUri("", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            command.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }
    data class Finishing(override val batchId: String, override val progress: MoveProgress) : GalleryMove
}

/** A single correlated consent, in process memory only. The Room journal remains
 * authoritative for an interrupted deletion. Neither a URI nor a journal row is consent. */
internal class GalleryMoveRuntime {
    private val mutable = MutableStateFlow<GalleryMove?>(null)
    val state = mutable.asStateFlow()

    @Synchronized fun beginPreparation(batch: String): Boolean {
        if (mutable.value != null) return false
        mutable.value = GalleryMove.Preparing(batch, MoveProgress(batch, "Проверка исходников", 0, 0))
        return true
    }

    @Synchronized fun prepared(batch: String, prepared: PreparedMediaStoreBatch) {
        check((mutable.value as? GalleryMove.Preparing)?.batchId == batch)
        mutable.value = GalleryMove.Ready(batch, prepared)
    }

    @Synchronized fun requestConsent(ready: GalleryMove.Ready): Boolean {
        if (mutable.value != ready) return false
        mutable.value = GalleryMove.Consent(ready.batchId, ready.batch)
        return true
    }

    @Synchronized fun deliver(result: Int) {
        val consent = mutable.value as? GalleryMove.Consent ?: return
        if (consent.result == null) mutable.value = consent.copy(result = result)
    }

    @Synchronized fun beginFinish(batch: String): GalleryMove.Consent? {
        val consent = mutable.value as? GalleryMove.Consent ?: return null
        if (consent.batchId != batch || consent.result == null) return null
        mutable.value = GalleryMove.Finishing(batch, MoveProgress(batch, "Проверка и удаление", 0, consent.batch.prepared.size))
        return consent
    }

    @Synchronized fun progress(batch: String, done: Int, total: Int) {
        val current = mutable.value ?: return
        if (current.batchId != batch) return
        val progress = current.progress.copy(done = done, total = total)
        mutable.value = when (current) {
            is GalleryMove.Preparing -> current.copy(progress = progress)
            is GalleryMove.Finishing -> current.copy(progress = progress)
            else -> current
        }
    }

    @Synchronized fun complete(batch: String) {
        val current = mutable.value
        if (current?.batchId == batch && (current is GalleryMove.Preparing || current is GalleryMove.Finishing)) {
            mutable.value = null
        }
    }
}
