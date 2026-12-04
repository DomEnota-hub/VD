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
    override fun getRefreshKey(state: PagingState<Long, ImportSource>): Long? = null

    override suspend fun load(params: LoadParams<Long>): LoadResult<Long, ImportSource> {
        val start = params.key ?: -1L
        var before = start.takeIf { it >= 0L }
        try {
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
                    return LoadResult.Page(page.items, previous[start], next)
                }
                before = next
            }
        } catch (c: CancellationException) { throw c }
        catch (e: Exception) { return LoadResult.Error(e) }
    }
}
