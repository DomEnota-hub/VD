package com.domenota.arcanum

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.first

/** Process-local only: never serialize private IDs, searches or row objects into a Bundle. */
internal class NavigationMemory:ViewModel(){
    private val states=LinkedHashMap<String,Any>(32,.75f,true)
    @Suppress("UNCHECKED_CAST")
    fun <T> state(key:String,initial:()->T):MutableState<T>{
        (states[key] as? MutableState<T>)?.let{return it}
        return mutableStateOf(initial()).also{
            states[key]=it
            if(states.size>512)states.remove(states.keys.first())
        }
    }
}
internal val LocalNavigationMemory=compositionLocalOf<NavigationMemory?>{null}
internal val LocalNavigationPrefix=compositionLocalOf{""}
@Composable internal fun <T> rememberNavigationState(key:String,initial:()->T):MutableState<T>{
    val owner=LocalNavigationMemory.current
    val prefix=LocalNavigationPrefix.current
    return remember(owner,prefix,key){owner?.state("$prefix/$key",initial) ?: mutableStateOf(initial())}
}
internal data class ViewportAnchor(val id:String?=null,val index:Int=0,val offset:Int=0){
    fun resolve(keys:List<String>):Int=(id?.let{keys.indexOf(it)}?.takeIf{it>=0} ?: index).coerceIn(0,(keys.size-1).coerceAtLeast(0))
}
@Composable internal fun rememberedListPosition(key:String,ready:Boolean,keys:List<String>?=null):LazyListState{
    val saved=rememberNavigationState("list:$key"){ViewportAnchor()}
    val state=remember(key){LazyListState()}
    val liveKeys by rememberUpdatedState(keys)
    LaunchedEffect(state,ready){if(ready){
        val count=snapshotFlow{state.layoutInfo.totalItemsCount}.first{it>0}
        val position=saved.value
        val index=liveKeys?.let{position.resolve(it)} ?: position.index.coerceIn(0,count-1)
        state.scrollToItem(index.coerceAtMost(count-1),position.offset)
        snapshotFlow{
            if(state.layoutInfo.totalItemsCount>0){
                val i=state.firstVisibleItemIndex
                ViewportAnchor(state.layoutInfo.visibleItemsInfo.firstOrNull{it.index==i}?.key as? String,i,state.firstVisibleItemScrollOffset)
            }else null
        }.collect{if(it!=null)saved.value=it}
    }}
    return state
}
@Composable internal fun rememberedGridPosition(key:String,ready:Boolean,keys:List<String>?=null):LazyGridState{
    val saved=rememberNavigationState("grid:$key"){ViewportAnchor()}
    val state=remember(key){LazyGridState()}
    val liveKeys by rememberUpdatedState(keys)
    LaunchedEffect(state,ready){if(ready){
        val count=snapshotFlow{state.layoutInfo.totalItemsCount}.first{it>0}
        val position=saved.value
        val index=liveKeys?.let{position.resolve(it)} ?: position.index.coerceIn(0,count-1)
        state.scrollToItem(index.coerceAtMost(count-1),position.offset)
        snapshotFlow{
            if(state.layoutInfo.totalItemsCount>0){
                val i=state.firstVisibleItemIndex
                ViewportAnchor(state.layoutInfo.visibleItemsInfo.firstOrNull{it.index==i}?.key as? String,i,state.firstVisibleItemScrollOffset)
            }else null
        }.collect{if(it!=null)saved.value=it}
    }}
    return state
}
@Composable internal fun rememberedScrollPosition(key:String,ready:Boolean=true):ScrollState{
    val saved=rememberNavigationState("scroll:$key"){0}
    val state=remember(key){ScrollState(0)}
    LaunchedEffect(state,ready){if(ready){
        val position=saved.value
        snapshotFlow{state.maxValue}.first{it!=Int.MAX_VALUE && it>0}
        state.scrollTo(position.coerceAtMost(state.maxValue))
        snapshotFlow{if(state.maxValue>0)state.value else null}.collect{if(it!=null)saved.value=it}
    }}
    return state
}
