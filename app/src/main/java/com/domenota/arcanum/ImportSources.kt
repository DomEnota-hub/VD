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

internal enum class GallerySort(val label:String,val column:String,val descending:Boolean){
    DATE("По дате добавления","date_added",true),
    NAME("По названию","_display_name",false),
    SIZE("По размеру","_size",true)
}
internal data class GalleryScope(val volume: String, val kind: SourceKind, val bucket: String? = null, val nameQuery: String = "",
    val sort:GallerySort?=null,val reverse:Boolean=false) {
    init { require(volume.isNotBlank() && kind != SourceKind.PDF) }
}
internal data class GalleryAlbum(val scope: GalleryScope, val name: String?, val count: Long)
internal data class GalleryPage(val items: List<ImportSource>, val nextBeforeId: Long?)

internal data class GalleryNavigation(val total:Int,val id:Long?=null,val rank:Int=0,val dateMs:Long?=null,val firstMs:Long?=null,val lastMs:Long?=null)
internal interface GalleryPickerData {
    val supportsNavigation:Boolean get()=false
    val supportsSorting:Boolean get()=false
    suspend fun sortedPage(scope:GalleryScope,offset:Int,limit:Int):GallerySortedPage=error("Sorting unavailable")
    suspend fun navigation(scope:GalleryScope,rank:Int?=null,id:Long?=null,day:Pair<Long,Long>?=null,bounds:Boolean=false):GalleryNavigation?=null
    suspend fun newerPage(scope:GalleryScope,afterId:Long,limit:Int=100):GalleryPage=GalleryPage(emptyList(),null)
    fun permissions(): GalleryPermissions
    suspend fun scopes(): List<GalleryScope>
    suspend fun page(scope: GalleryScope, beforeId: Long? = null, limit: Int = 100): GalleryPage
    suspend fun albums(scope: GalleryScope): List<GalleryAlbum>
}

/** Queries only local MediaStore collections visible to current runtime grants. */
internal class GallerySources(context: Context, private val isAuthorized: () -> Boolean) : GalleryPickerData {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver
    override val supportsNavigation=true
    override val supportsSorting=true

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

    /** Read current metadata under current provider grants; never trust a retained URI as a grant. */
    suspend fun revalidate(sources:List<ImportSource>):List<ImportSource> = withContext(Dispatchers.IO){
        val valid=ArrayList<ImportSource>()
        val available=scopes()
        for(source in sources){
            requireAccess()
            try{
                requireGalleryGrant(source.kind)
                val uri=Uri.parse(source.uri)
                val allowed=available.any{scope->scope.kind==source.kind && ContentUris.withAppendedId(collection(scope),galleryUriId(source.uri) ?: -1L)==uri}
                if(!allowed)continue
                val flags=buildList{if(Build.VERSION.SDK_INT>=29)add("is_pending = 0");if(Build.VERSION.SDK_INT>=30)add("is_trashed = 0")}.joinToString(" AND ").ifBlank{null}
                val current=resolver.query(uri,arrayOf("_display_name","mime_type","_size"),flags,null,null)?.use{cursor->
                    if(!cursor.moveToFirst())null else {
                        val name=cursor.stringOrNull(0);val mime=cursor.stringOrNull(1)
                        if(name.isNullOrBlank() || mime==null || sourceKind(mime)!=source.kind)null
                        else ImportSource(source.uri,name,mime,cursor.sizeOrNull(2),source.kind)
                    }
                }
                requireAccess()
                if(current==source)valid+=source
            }catch(c:CancellationException){throw c}catch(_:Exception){requireAccess()}
        }
        valid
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
        if (beforeId != null) { clauses += "_id < ?"; args += beforeId.toString() }
        return clauses.joinToString(" AND ").ifBlank { null } to args.toTypedArray()
    }

    private fun requireGalleryGrant(kind: SourceKind) {
        val current = permissions()
        val grant = if (kind == SourceKind.IMAGE) current.images else current.videos
        if (grant == GalleryAccess.NONE) throw SecurityException("Gallery permission is absent")
    }

    /** Metadata-only queries in the provider's authorized scope. No materialized catalog ID list. */
    override suspend fun navigation(scope:GalleryScope,rank:Int?,id:Long?,day:Pair<Long,Long>?,bounds:Boolean):GalleryNavigation?=withContext(Dispatchers.IO) {
        requireAccess();requireGalleryGrant(scope.kind)
        if(scope.sort!=null)return@withContext sortedNavigation(scope,rank,id,day,bounds)
        val (base,baseArgs)=selection(scope,null)
        val clauses=mutableListOf<String>();val args=baseArgs.toMutableList()
        base?.let{clauses+=it}
        clauses+="_display_name IS NOT NULL AND length(trim(_display_name))>0 AND mime_type LIKE ? AND length(trim(mime_type))>6 AND mime_type NOT LIKE '%/*'"
        args+=if(scope.kind==SourceKind.IMAGE)"image/%" else "video/%"
        if(scope.nameQuery.isNotBlank()){clauses+="_display_name GLOB ?";args+=galleryNameGlob(scope.nameQuery)}
        val where=clauses.joinToString(" AND ")
        val uri=collection(scope)
        fun read(extra:String="",extraArgs:List<String> = emptyList(),order:String="_id DESC") = resolver.query(uri,arrayOf("_id","date_added","_display_name"),where+(if(extra.isBlank())"" else " AND ($extra)"),(args+extraArgs).toTypedArray(),order)
            ?: throw IllegalStateException("Gallery navigation unavailable")
        val total=read().use{it.count};requireAccess()
        fun row(cursor:Cursor):Pair<Long,Long?>? {
            if(cursor.isBeforeFirst || cursor.isAfterLast)return null
            val value=cursor.getLong(0);val date=cursor.getLong(1).takeIf{it>0 && it<=Long.MAX_VALUE/1000L}?.times(1000L)
            if(!cursor.getString(2).orEmpty().contains(scope.nameQuery,ignoreCase=true))return null
            return value to date
        }
        fun edge(extra:String,values:List<String>,order:String):Pair<Long,Long?>?=read(extra,values,order).use{if(it.moveToFirst())row(it)else null}
        val first=if(bounds)edge("date_added>0",emptyList(),"date_added ASC,_id ASC")?.second else null
        val last=if(bounds)edge("date_added>0",emptyList(),"date_added DESC,_id DESC")?.second else null
        val target=when {
            day!=null->{val (from,to)=day;val low=from/1000L;val high=to/1000L
                val same=edge("date_added>=? AND date_added<?",listOf(low.toString(),high.toString()),"date_added DESC,_id DESC")
                same ?: listOfNotNull(edge("date_added>0 AND date_added<?",listOf(low.toString()),"date_added DESC,_id DESC"),edge("date_added>=?",listOf(high.toString()),"date_added ASC,_id DESC")).minWithOrNull(compareBy<Pair<Long,Long?>>{val d=it.second ?: Long.MAX_VALUE; if(d<from)from-d else d-to}.thenByDescending{it.second})
            }
            rank!=null && total>0->read().use{if(it.moveToPosition(rank.coerceIn(0,total-1)))row(it)else null}
            id!=null->edge("_id=?",listOf(id.toString()),"_id DESC")
            else->null
        }
        val actualRank=if(target!=null)read("_id>?",listOf(target.first.toString())).use{it.count} else 0
        requireAccess();requireGalleryGrant(scope.kind)
        GalleryNavigation(total,target?.first,actualRank,target?.second,first,last)
    }

    /** Ordered provider cursors, with only a bounded window of metadata materialized.
     * Unknown dates/sizes form a separate last partition in both directions. */
    private data class SortedQuery(val scope:GalleryScope,val where:String,val args:List<String>,val order:String,val known:String?,val unknown:String?)
    private fun sortedQuery(scope:GalleryScope):SortedQuery {
        val sort=requireNotNull(scope.sort)
        val (base,baseArgs)=selection(scope,null)
        val clauses=mutableListOf<String>();val args=baseArgs.toMutableList()
        base?.let{clauses+=it}
        clauses+="_display_name IS NOT NULL AND length(trim(_display_name))>0 AND mime_type LIKE ? AND length(trim(mime_type))>6 AND mime_type NOT LIKE '%/*'"
        args+=if(scope.kind==SourceKind.IMAGE)"image/%" else "video/%"
        if(scope.nameQuery.isNotBlank()){clauses+="_display_name GLOB ?";args+=galleryNameGlob(scope.nameQuery)}
        val desc=sort.descending.xor(scope.reverse)
        val direction=if(desc)"DESC" else "ASC"
        val known=when(sort){GallerySort.DATE->"date_added>0";GallerySort.SIZE->"_size>=0";else->null}
        val unknown=known?.let{"NOT ($it) OR ${sort.column} IS NULL"}
        val column=if(sort==GallerySort.NAME)"_display_name COLLATE NOCASE" else sort.column
        return SortedQuery(scope,clauses.joinToString(" AND "),args,"$column $direction,_id $direction",known,unknown)
    }
    private fun sortedCursor(q:SortedQuery,partition:String?,extra:String?=null,extraArgs:List<String> = emptyList(),
        order:String=q.order):Cursor {
        val where=listOfNotNull(q.where,partition?.let{"($it)"},extra?.let{"($it)"}).joinToString(" AND ")
        val actualOrder=if(partition!=null && partition==q.unknown && order==q.order)"_id "+q.order.substringAfterLast(' ') else order
        return resolver.query(collection(q.scope),arrayOf("_id","_display_name","mime_type","_size","date_added"),
            where,(q.args+extraArgs).toTypedArray(),actualOrder) ?: error("Gallery sort unavailable")
    }
    private fun partitions(q:SortedQuery):List<String?> = if(q.known==null)listOf(null) else listOf(q.known,q.unknown)
    private fun validSortedRow(cursor:Cursor,scope:GalleryScope):ImportSource?{
        val name=cursor.stringOrNull(1);val mime=cursor.stringOrNull(2)
        if(name.isNullOrBlank() || mime==null || sourceKind(mime)!=scope.kind || !name.contains(scope.nameQuery,ignoreCase=true))return null
        return ImportSource(ContentUris.withAppendedId(collection(scope),cursor.getLong(0)).toString(),name,mime,cursor.sizeOrNull(3),scope.kind)
    }
    override suspend fun sortedPage(scope:GalleryScope,offset:Int,limit:Int):GallerySortedPage=withContext(Dispatchers.IO){
        require(offset>=0 && limit in 1..200);requireAccess();requireGalleryGrant(scope.kind)
        val q=sortedQuery(scope)
        val items=ArrayList<ImportSource>(limit)
        var skipped=offset;var total=0L;var remaining=limit
        for(partition in partitions(q)){
            sortedCursor(q,partition).use{cursor->
                total+=cursor.count.toLong()
                if(skipped>=cursor.count){skipped-=cursor.count;return@use}
                if(remaining>0 && cursor.moveToPosition(skipped)){
                    do{
                        requireAccess()
                        // The SQL predicate and returned metadata must agree.
                        val row=validSortedRow(cursor,scope)
                        if(row!=null)items+=row
                        remaining--
                    }while(remaining>0 && cursor.moveToNext())
                }
                skipped=0
            }
        }
        requireAccess();requireGalleryGrant(scope.kind)
        GallerySortedPage(items,total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }
    private suspend fun sortedNavigation(scope:GalleryScope,rank:Int?,id:Long?,day:Pair<Long,Long>?,bounds:Boolean):GalleryNavigation{
        val q=sortedQuery(scope)
        var total=0L;var foundId:Long?=null;var foundDate:Long?=null;var foundRank=0
        fun date(c:Cursor)=c.getLong(4).takeIf{it>0 && it<=Long.MAX_VALUE/1000L}?.times(1000L)
        fun edge(extra:String,values:List<String>,order:String):Pair<Long,Long?>? =
            sortedCursor(q,null,extra,values,order).use{if(it.moveToFirst())it.getLong(0) to date(it) else null}
        val first=if(bounds)edge("date_added>0",emptyList(),"date_added ASC,_id ASC")?.second else null
        val last=if(bounds)edge("date_added>0",emptyList(),"date_added DESC,_id DESC")?.second else null
        val targetId=if(day!=null){
            val (from,to)=day
            edge("date_added>=? AND date_added<?",listOf((from/1000L).toString(),(to/1000L).toString()),q.order)?.first
                ?: listOfNotNull(edge("date_added>0 AND date_added<?",listOf((from/1000L).toString()),"date_added DESC,_id DESC"),
                    edge("date_added>=?",listOf((to/1000L).toString()),"date_added ASC,_id ASC"))
                    .minByOrNull{val d=it.second ?: Long.MAX_VALUE;if(d<from)from-d else d-to}?.first
        }else id
        for(partition in partitions(q)){
            sortedCursor(q,partition).use{cursor->
                val base=total;total+=cursor.count
                if(foundId==null){
                    if(rank!=null && rank>=base && rank<total && cursor.moveToPosition((rank-base).toInt())){
                        foundId=cursor.getLong(0);foundDate=date(cursor);foundRank=rank
                    }else if(targetId!=null){
                        val target=sortedCursor(q,partition,"_id=?",listOf(targetId.toString())).use{row->
                            if(!row.moveToFirst())null else {
                                val key=when(scope.sort){GallerySort.NAME->row.getString(1);GallerySort.SIZE->row.getLong(3).toString();else->row.getLong(4).toString()}
                                Triple(row.getLong(0),date(row),key)
                            }
                        }
                        if(target!=null){
                            val mode=requireNotNull(scope.sort)
                            val compare=if(mode.descending.xor(scope.reverse))">" else "<"
                            val col=if(mode==GallerySort.NAME)"_display_name COLLATE NOCASE" else mode.column
                            val idOnly=partition!=null && partition==q.unknown
                            val preceding=if(idOnly)"_id $compare ?" else "$col $compare ? OR ($col = ? AND _id $compare ?)"
                            val values=if(idOnly)listOf(target.first.toString()) else listOf(target.third,target.third,target.first.toString())
                            val position=try{sortedCursor(q,partition,preceding,values).use{it.count}}
                                catch(e:CancellationException){throw e}
                                catch(_:Exception){
                                    var index=-1
                                    while(cursor.moveToNext()){requireAccess();if(cursor.getLong(0)==targetId){index=cursor.position;break}}
                                    index
                                }
                            if(position>=0){foundId=target.first;foundDate=target.second;foundRank=(base+position).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()}
                        }
                    }
                }
            }
        }
        requireAccess();requireGalleryGrant(scope.kind)
        return GalleryNavigation(total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),foundId,foundRank,foundDate,first,last)
    }

    /** Keyset pages bounded to at most 200 rows; no OFFSET scan or thumbnail decoding. */
    override suspend fun page(scope: GalleryScope, beforeId: Long?, limit: Int): GalleryPage =
        pageDirection(scope,beforeId,null,limit)
    override suspend fun newerPage(scope:GalleryScope,afterId:Long,limit:Int):GalleryPage=pageDirection(scope,null,afterId,limit)
    private suspend fun pageDirection(scope:GalleryScope,beforeId:Long?,afterId:Long?,limit:Int):GalleryPage=withContext(Dispatchers.IO) {
            require(limit in 1..200)
            requireAccess()
            requireGalleryGrant(scope.kind)
            val (baseWhere, baseArgs) = selection(scope, beforeId)
            val where=if(afterId==null)baseWhere else listOfNotNull(baseWhere,"_id > ?").joinToString(" AND ")
            val args=if(afterId==null)baseArgs else baseArgs+afterId.toString()
            val queryArgs = Bundle().apply {
                if (where != null) putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, if(afterId==null)"_id DESC" else "_id ASC")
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
                        check(id >= 0 && (last == null || if(afterId==null)id < last!! else id > last!!) &&
                            (beforeId == null || id < beforeId) && (afterId==null || id>afterId)) { "MediaStore ordering not honored" }
                        last = id
                        scanned++
                        val name = cursor.stringOrNull(1)
                        val mime = cursor.stringOrNull(2)
                        if (!name.isNullOrBlank() && mime != null && sourceKind(mime) == scope.kind &&
                            (scope.nameQuery.isBlank() || name.contains(scope.nameQuery,ignoreCase=true))) {
                            items += ImportSource(ContentUris.withAppendedId(uri, id).toString(),
                                name, mime, cursor.sizeOrNull(3), scope.kind)
                        }
                    }
                } ?: throw IllegalStateException("MediaStore query unavailable")
            requireAccess()
            GalleryPage(if(afterId==null)items else items.asReversed(), if (scanned == limit) last else null)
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

/** Merge independent picker results without merging their permission flags. */
internal fun combineDocumentSelections(parts: List<DocumentSelection>): DocumentSelection {
    val accepted = linkedMapOf<String, ImportSource>()
    val rejected = linkedMapOf<String, RejectedSource>()
    val temporary = mutableSetOf<String>()
    for (part in parts) {
        for (source in part.accepted) accepted[source.uri] = source
        for (row in part.rejected) rejected[row.uri] = row
        temporary += part.temporaryUris
    }
    return DocumentSelection(accepted.values.toList(), rejected.values.filterNot { it.uri in accepted },
        temporary.intersect(accepted.keys))
}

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
    suspend fun readResult(data: Intent, excluded: Set<String> = emptySet()): DocumentSelection =
        readSelection(data, fromShare = false, excluded = excluded)

    suspend fun readShare(data: Intent): DocumentSelection =
        readSelection(data, fromShare = true)

    private suspend fun readSelection(data: Intent, fromShare: Boolean, excluded: Set<String> = emptySet()): DocumentSelection =
        withContext(Dispatchers.IO) {
        requireAccess()
        val accepted = mutableListOf<ImportSource>()
        val rejected = mutableListOf<RejectedSource>()
        val temporary = mutableSetOf<String>()
        val uris = if (fromShare) shareResultUris(data) else documentResultUris(data)
        for (uri in uris) {
            requireAccess()
            val key = uri.toString()
            if (key in excluded) continue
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
                        series: com.domenota.arcanum.database.ImportSeriesPlan?=null,
                        assignments:com.domenota.arcanum.database.ImportAssignments=com.domenota.arcanum.database.ImportAssignments()): String {
        if (!isAuthorized()) throw ImportAccessDenied()
        require(Regex("[A-Za-z0-9_-]{1,100}").matches(requestId))
        val distinct=sources.distinctBy {it.uri}
        val selected=if(series==null)distinct else orderedSeriesSources(distinct)
        require(selected.isNotEmpty())
        assignments.validate()
        val batch = ImportBatchEntity(requestId, mode.name, now(),seriesId=series?.seriesId,season=series?.season,firstEpisode=series?.firstEpisode,
            assignmentTagIds=com.domenota.arcanum.database.ImportAssignments.encode(assignments.tagIds),
            assignmentPersonIds=com.domenota.arcanum.database.ImportAssignments.encode(assignments.personIds),assignmentCollectionId=assignments.collectionId)
        val items = selected.mapIndexed { index, source ->
            val itemId = UUID.nameUUIDFromBytes("$requestId:$index".toByteArray(Charsets.UTF_8)).toString()
            ImportItemEntity(itemId, requestId, index, source.uri,
                source.name, source.mime, source.kind.name, source.size)
        }
        currentCoroutineContext().ensureActive()
        if (!isAuthorized()) throw ImportAccessDenied()
        dao.enqueueOnceWithLink(batch, items, assignments.sourceLink)
        return requestId
    }
}

private fun Cursor.stringOrNull(index: Int): String? =
    if (isNull(index)) null else getString(index)

private fun Cursor.sizeOrNull(index: Int): Long? =
    if (isNull(index)) null else getLong(index).takeIf { it >= 0L }

internal fun orderedSeriesSources(sources: Collection<ImportSource>): List<ImportSource> =
    sources.sortedWith(compareBy<ImportSource> {naturalEpisodeKey(com.domenota.arcanum.database.catalogKey(it.name))}.thenBy {it.uri})

/** GLOB uses literal character sets, retaining case alternatives even for Cyrillic. */
internal fun galleryNameGlob(term:String):String=buildString {
    append('*')
    term.forEach{c->
        when(c){'['->append("[[]");'*'->append("[*]");'?'->append("[?]");else->{
            val variants=listOf(c,c.uppercaseChar(),c.lowercaseChar(),c.titlecaseChar()).distinct()
            if(variants.size>1)append(variants.joinToString("","[","]")) else append(c)
        }}
    }
    append('*')
}
