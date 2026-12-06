package com.domenota.arcanum

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class GallerySortedPage(val items:List<ImportSource>,val total:Int)
internal class GallerySortedPagingSource(private val data:GalleryPickerData,private val scope:GalleryScope,
    private val authorized:()->Boolean):PagingSource<Long,ImportSource>(){
    override fun getRefreshKey(state:PagingState<Long,ImportSource>):Long? {
        val page=state.anchorPosition?.let{state.closestPageToPosition(it)} ?: return null
        return page.prevKey?.plus(100L) ?: 0L
    }
    override suspend fun load(params:LoadParams<Long>):LoadResult<Long,ImportSource>{
        try{
            var offset=(params.key ?: 0L).coerceIn(0L,Int.MAX_VALUE.toLong()).toInt()
            val backwards=params is LoadParams.Prepend
            while(true){
                currentCoroutineContext().ensureActive()
                if(!authorized())throw ImportAccessDenied()
                val page=data.sortedPage(scope,offset,100)
                if(!authorized())throw ImportAccessDenied()
                val prev=if(offset>0)(offset-100).coerceAtLeast(0).toLong() else null
                val next=(offset.toLong()+100).takeIf{it<page.total}
                if(page.items.isNotEmpty() || (if(backwards)prev else next)==null)
                    return LoadResult.Page(page.items,prev,next)
                offset=requireNotNull(if(backwards)prev else next).toInt()
            }
        }catch(c:CancellationException){throw c}catch(e:Exception){return LoadResult.Error(e)}
    }
}
