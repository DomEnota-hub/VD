package com.domenota.arcanum

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class GalleryPagingSource(
    private val data: GalleryPickerData,
    private val scope: GalleryScope,
    private val authorized: () -> Boolean
) : PagingSource<Long, ImportSource>() {
    // -1 is the initial page; actual MediaStore ids are nonnegative.
    private val previous = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    override fun getRefreshKey(state: PagingState<Long, ImportSource>): Long? = if(!data.supportsNavigation)null else state.anchorPosition?.let{state.closestItemToPosition(it)}?.uri?.let(::galleryUriId)?.takeIf{it<Long.MAX_VALUE}?.plus(1)
    private fun newerKey(id:Long):Long?=id.takeIf{it in 0..Long.MAX_VALUE-2}?.let{-(it+2)}

    override suspend fun load(params: LoadParams<Long>): LoadResult<Long, ImportSource> {
        val start = params.key ?: -1L
        var before = start.takeIf { it >= 0L }
        try {
            if(start < -1L && data.supportsNavigation){
                var after=-(start+2)
                while(true){
                    currentCoroutineContext().ensureActive();if(!authorized())throw ImportAccessDenied()
                    val page=data.newerPage(scope,after,100);if(!authorized())throw ImportAccessDenied()
                    val next=page.nextBeforeId;check(next==null || next>after)
                    if(page.items.isNotEmpty() || next==null){val oldest=page.items.lastOrNull()?.uri?.let(::galleryUriId);return LoadResult.Page(page.items,next?.let(::newerKey),oldest ?: after)}
                    after=requireNotNull(next)
                }
            }
            require(start >= -1L)
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!authorized()) throw ImportAccessDenied()
                val page = data.page(scope, before, 100)
                if (!authorized()) throw ImportAccessDenied()
                val next = page.nextBeforeId
                check(next == null || (next >= 0L && (before == null || next < before))) {
                    "Gallery cursor did not advance"
                }
                check(page.items.all { it.kind == scope.kind })
                if (page.items.isNotEmpty() || next == null) {
                    if (next != null) previous[next] = start
                    val prior=previous[start] ?: if(data.supportsNavigation && start>=0L)page.items.firstOrNull()?.uri?.let(::galleryUriId)?.let(::newerKey) else null
                    return LoadResult.Page(page.items, prior, next)
                }
                before = next
            }
        } catch (c: CancellationException) { throw c }
        catch (e: Exception) { return LoadResult.Error(e) }
    }
}

internal fun galleryUriId(uri:String):Long?=uri.substringAfterLast('/').toLongOrNull()?.takeIf{it>=0}
