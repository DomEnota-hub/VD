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
@Composable internal fun rememberedListPosition(key:String,ready:Boolean):LazyListState{
    val saved=rememberNavigationState("list:$key"){0 to 0}
    val state=remember(key){LazyListState(saved.value.first,saved.value.second)}
    LaunchedEffect(state,ready){if(ready)snapshotFlow{
        if(state.layoutInfo.totalItemsCount>0)state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset else null
    }.collect{if(it!=null)saved.value=it}}
    return state
}
@Composable internal fun rememberedGridPosition(key:String,ready:Boolean):LazyGridState{
    val saved=rememberNavigationState("grid:$key"){0 to 0}
    val state=remember(key){LazyGridState(saved.value.first,saved.value.second)}
    LaunchedEffect(state,ready){if(ready)snapshotFlow{
        if(state.layoutInfo.totalItemsCount>0)state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset else null
    }.collect{if(it!=null)saved.value=it}}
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
