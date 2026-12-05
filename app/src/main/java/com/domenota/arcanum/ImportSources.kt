package com.domenota.arcanum

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.domenota.arcanum.database.ImportBatchEntity
import com.domenota.arcanum.database.ImportDao
import com.domenota.arcanum.database.ImportItemEntity
import com.domenota.arcanum.database.ImportMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

internal enum class SourceKind { IMAGE, VIDEO, PDF }

internal fun sourceKind(mime: String?): SourceKind? {
    val type = mime?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (type.endsWith("/*")) return null
    return when {
        type.startsWith("image/") && type.length > 6 -> SourceKind.IMAGE
        type.startsWith("video/") && type.length > 6 -> SourceKind.VIDEO
        type == "application/pdf" -> SourceKind.PDF
        else -> null
    }
}

internal data class ImportSource(
    val uri: String,
    val name: String,
    val mime: String,
    val size: Long?,
    val kind: SourceKind
) {
    init {
        require(Uri.parse(uri).scheme == ContentResolver.SCHEME_CONTENT &&
            !Uri.parse(uri).authority.isNullOrBlank())
        require(name.isNotBlank() && sourceKind(mime) == kind)
        require(size == null || size >= 0L)
    }
}

internal data class SourceSummary(val count: Int, val knownBytes: Long,
                                  val unknownCount: Int, val overflow: Boolean)

internal fun summarizeSources(sources: Collection<ImportSource>): SourceSummary {
    var bytes = 0L
    var unknown = 0
    var overflow = false
    for (source in sources) {
        val size = source.size
        if (size == null) unknown++
        else if (Long.MAX_VALUE - bytes < size) {
            overflow = true
            bytes = Long.MAX_VALUE
        } else bytes += size
    }
    return SourceSummary(sources.size, bytes, unknown, overflow)
}

internal enum class GalleryAccess { NONE, SELECTED, FULL }
internal data class GalleryPermissions(val images: GalleryAccess, val videos: GalleryAccess)

internal data class GalleryScope(val volume: String, val kind: SourceKind, val bucket: String? = null, val nameQuery: String = "") {
    init { require(volume.isNotBlank() && kind != SourceKind.PDF) }
}
internal data class GalleryAlbum(val scope: GalleryScope, val name: String?, val count: Long)
internal data class GalleryPage(val items: List<ImportSource>, val nextBeforeId: Long?)

internal interface GalleryPickerData {
    fun permissions(): GalleryPermissions
    suspend fun scopes(): List<GalleryScope>
    suspend fun page(scope: GalleryScope, beforeId: Long? = null, limit: Int = 100): GalleryPage
    suspend fun albums(scope: GalleryScope): List<GalleryAlbum>
}

/** Queries only local MediaStore collections visible to current runtime grants. */
internal class GallerySources(context: Context, private val isAuthorized: () -> Boolean) : GalleryPickerData {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    private suspend fun requireAccess() {
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
    }

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun permissions(): GalleryPermissions {
        if (Build.VERSION.SDK_INT < 33) {
            val value = if (granted(Manifest.permission.READ_EXTERNAL_STORAGE)) GalleryAccess.FULL else GalleryAccess.NONE
            return GalleryPermissions(value, value)
        }
        val partial = Build.VERSION.SDK_INT >= 34 &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        fun status(permission: String) = when {
            granted(permission) -> GalleryAccess.FULL
            partial -> GalleryAccess.SELECTED
            else -> GalleryAccess.NONE
        }
        return GalleryPermissions(status(Manifest.permission.READ_MEDIA_IMAGES),
            status(Manifest.permission.READ_MEDIA_VIDEO))
    }

    override suspend fun scopes(): List<GalleryScope> = withContext(Dispatchers.IO) {
        requireAccess()
        val grants = permissions()
        val volumes = if (Build.VERSION.SDK_INT >= 29) MediaStore.getExternalVolumeNames(context).sorted()
            else listOf("external")
        volumes.flatMap { volume ->
            buildList {
                if (grants.images != GalleryAccess.NONE) add(GalleryScope(volume, SourceKind.IMAGE))
                if (grants.videos != GalleryAccess.NONE) add(GalleryScope(volume, SourceKind.VIDEO))
            }
        }
    }

    private fun collection(scope: GalleryScope): Uri = when (scope.kind) {
        SourceKind.IMAGE -> MediaStore.Images.Media.getContentUri(scope.volume)
        SourceKind.VIDEO -> MediaStore.Video.Media.getContentUri(scope.volume)
        SourceKind.PDF -> error("PDF is selected through documents")
    }

    private fun selection(scope: GalleryScope, beforeId: Long?): Pair<String?, Array<String>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 29) clauses += "is_pending = 0"
        if (Build.VERSION.SDK_INT >= 30) clauses += "is_trashed = 0"
        if (scope.bucket != null) {
            if (scope.bucket.isEmpty()) clauses += "bucket_id IS NULL"
            else { clauses += "bucket_id = ?"; args += scope.bucket }
        }
        // Bound search term, never SQL assembled from a filename.
        if (scope.nameQuery.isNotBlank()) {
            val literal=scope.nameQuery.take(160).replace("!","!!").replace("%","!%").replace("_","!_")
            clauses += "_display_name LIKE ? ESCAPE '!'"
            args += "%$literal%"
        }
        if (beforeId != null) { clauses += "_id < ?"; args += beforeId.toString() }
        return clauses.joinToString(" AND ").ifBlank { null } to args.toTypedArray()
    }

    private fun requireGalleryGrant(kind: SourceKind) {
        val current = permissions()
        val grant = if (kind == SourceKind.IMAGE) current.images else current.videos
        if (grant == GalleryAccess.NONE) throw SecurityException("Gallery permission is absent")
    }

    /** Keyset pages bounded to at most 200 rows; no OFFSET scan or thumbnail decoding. */
    override suspend fun page(scope: GalleryScope, beforeId: Long?, limit: Int): GalleryPage =
        withContext(Dispatchers.IO) {
            require(limit in 1..200)
            requireAccess()
            requireGalleryGrant(scope.kind)
            val (where, args) = selection(scope, beforeId)
            val queryArgs = Bundle().apply {
                if (where != null) putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "_id DESC")
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            }
            val uri = collection(scope)
            val items = ArrayList<ImportSource>(limit)
            var last: Long? = null
            var scanned = 0
            resolver.query(uri, arrayOf("_id", "_display_name", "mime_type", "_size"), queryArgs, null)
                ?.use { cursor ->
                    while (scanned < limit && cursor.moveToNext()) {
                        requireAccess()
                        val id = cursor.getLong(0)
                        check(id >= 0 && (last == null || id < last!!) &&
                            (beforeId == null || id < beforeId)) { "MediaStore ordering not honored" }
                        last = id
                        scanned++
                        val name = cursor.stringOrNull(1)
                        val mime = cursor.stringOrNull(2)
                        if (!name.isNullOrBlank() && mime != null && sourceKind(mime) == scope.kind) {
                            items += ImportSource(ContentUris.withAppendedId(uri, id).toString(),
                                name, mime, cursor.sizeOrNull(3), scope.kind)
                        }
                    }
                } ?: throw IllegalStateException("MediaStore query unavailable")
            requireAccess()
            GalleryPage(items, if (scanned == limit) last else null)
        }

    /** One streaming cursor per type/volume. Only aggregate album counts remain in memory. */
    override suspend fun albums(scope: GalleryScope): List<GalleryAlbum> = withContext(Dispatchers.IO) {
        requireAccess()
        requireGalleryGrant(scope.kind)
        val root = scope.copy(bucket = null,nameQuery="")
        val (where, args) = selection(root, null)
        val counts = linkedMapOf<String, Pair<String?, Long>>()
        resolver.query(collection(root), arrayOf("bucket_id", "bucket_display_name"),
            where, args, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                requireAccess()
                val bucket = cursor.stringOrNull(0).orEmpty()
                val previous = counts[bucket]
                counts[bucket] = (previous?.first ?: cursor.stringOrNull(1)) to
                    Math.addExact(previous?.second ?: 0L, 1L)
            }
        } ?: throw IllegalStateException("MediaStore albums unavailable")
        requireAccess()
        counts.map { (bucket, data) -> GalleryAlbum(root.copy(bucket = bucket), data.first, data.second) }
            .sortedWith(compareBy<GalleryAlbum> { it.name.orEmpty().lowercase(Locale.ROOT) }.thenBy { it.scope.bucket })
    }
}

internal enum class SourceRejection { INVALID_URI, UNSUPPORTED_TYPE, METADATA_UNAVAILABLE, READ_PERMISSION, TEMPORARY_GRANT }
internal data class RejectedSource(val uri: String, val reason: SourceRejection)
internal data class DocumentSelection(val accepted: List<ImportSource>, val rejected: List<RejectedSource>,
                                      val temporaryUris: Set<String> = emptySet())

/** Default picker remains read-only. Import may request optional exact document write grants; persist them only after explicit MOVE. */
internal fun documentPickerIntent(allowMoveWrite: Boolean = false): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "*/*"
    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    if(allowMoveWrite)addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
}

internal fun documentResultUris(data: Intent): List<Uri> = linkedSetOf<Uri>().apply {
    data.data?.let(::add)
    data.clipData?.let { clip ->
        for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(::add)
    }
}.toList()

internal class DocumentSources(context: Context, private val isAuthorized: () -> Boolean) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    private suspend fun requireAccess() {
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
    }

    /**
     * Called only after unlock, on RESULT_OK. Return temporary grants separately,
     * rather than promise recovery after process death. Never request write/delete.
     */
    suspend fun readResult(data: Intent): DocumentSelection =
        readSelection(data, fromShare = false)

    suspend fun readShare(data: Intent): DocumentSelection =
        readSelection(data, fromShare = true)

    private suspend fun readSelection(data: Intent, fromShare: Boolean): DocumentSelection =
        withContext(Dispatchers.IO) {
        requireAccess()
        val accepted = mutableListOf<ImportSource>()
        val rejected = mutableListOf<RejectedSource>()
        val temporary = mutableSetOf<String>()
        val uris = if (fromShare) shareResultUris(data) else documentResultUris(data)
        for (uri in uris) {
            requireAccess()
            val key = uri.toString()
            if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) {
                rejected += RejectedSource(key, SourceRejection.INVALID_URI)
                continue
            }
            try {
                val mime = resolver.getType(uri)
                val kind = sourceKind(mime)
                if (mime == null || kind == null) {
                    rejected += RejectedSource(key, SourceRejection.UNSUPPORTED_TYPE)
                    continue
                }
                val source = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) null else {
                        val name = cursor.stringOrNull(0)
                        if (name.isNullOrBlank()) null
                        else ImportSource(key, name, mime, cursor.sizeOrNull(1), kind)
                    }
                }
                if (source == null) {
                    rejected += RejectedSource(key, SourceRejection.METADATA_UNAVAILABLE)
                    continue
                }
                requireAccess()
                fun persisted() = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
                if (!persisted() && data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 &&
                    data.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
                    try {
                        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: SecurityException) {
                        // Provider did not allow a durable grant; keep the rejection explicit.
                    }
                }
                if (persisted()) {
                    accepted += source
                } else if (fromShare && appContext.checkUriPermission(uri, android.os.Process.myPid(),
                        android.os.Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                        PackageManager.PERMISSION_GRANTED) {
                    // A share grant is temporary. Queue must report a lost source and
                    // request reselection after death/reboot, never assume durable access.
                    temporary += key
                    accepted += source
                } else rejected += RejectedSource(key, SourceRejection.TEMPORARY_GRANT)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                rejected += RejectedSource(key, SourceRejection.READ_PERMISSION)
            } catch (_: Exception) {
                rejected += RejectedSource(key, SourceRejection.METADATA_UNAVAILABLE)
            }
        }
        requireAccess()
        DocumentSelection(accepted, rejected, temporary)
    }
}

/** Enqueue only an explicit selection. This does not start a worker or delete a source. */
internal class ImportSelectionQueue(private val dao: ImportDao, private val isAuthorized: () -> Boolean,
                                    private val now: () -> Long = System::currentTimeMillis) {
    suspend fun enqueue(sources: Collection<ImportSource>, mode: ImportMode = ImportMode.MOVE,
                        requestId: String = UUID.randomUUID().toString(),
                        series: com.domenota.arcanum.database.ImportSeriesPlan?=null): String {
        if (!isAuthorized()) throw ImportAccessDenied()
        require(Regex("[A-Za-z0-9_-]{1,100}").matches(requestId))
        val distinct=sources.distinctBy {it.uri}
        val selected=if(series==null)distinct else orderedSeriesSources(distinct)
        require(selected.isNotEmpty())
        val batch = ImportBatchEntity(requestId, mode.name, now(),seriesId=series?.seriesId,season=series?.season,firstEpisode=series?.firstEpisode)
        val items = selected.mapIndexed { index, source ->
            val itemId = UUID.nameUUIDFromBytes("$requestId:$index".toByteArray(Charsets.UTF_8)).toString()
            ImportItemEntity(itemId, requestId, index, source.uri,
                source.name, source.mime, source.kind.name, source.size)
        }
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
        dao.enqueueOnce(batch, items)
        return requestId
    }
}

private fun Cursor.stringOrNull(index: Int): String? =
    if (isNull(index)) null else getString(index)

private fun Cursor.sizeOrNull(index: Int): Long? =
    if (isNull(index)) null else getLong(index).takeIf { it >= 0L }

internal fun orderedSeriesSources(sources: Collection<ImportSource>): List<ImportSource> =
    sources.sortedWith(compareBy<ImportSource> {naturalEpisodeKey(com.domenota.arcanum.database.catalogKey(it.name))}.thenBy {it.uri})
