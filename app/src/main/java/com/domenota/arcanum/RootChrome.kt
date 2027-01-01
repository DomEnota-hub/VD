package com.domenota.arcanum

import androidx.compose.runtime.*

internal class RootChrome {
    val nested = mutableStateListOf<Any>()
    var viewer by mutableStateOf<RootViewerSlot?>(null)
    var stopVideoPreview by mutableStateOf<(() -> Unit)?>(null)
    var shuffle by mutableStateOf<RootShuffleAction?>(null)
    val selection = mutableStateListOf<Any>()
    val selecting: Boolean get() = selection.isNotEmpty()
    val hidden: Boolean get() = selecting || nested.isNotEmpty() || viewer!=null
}
internal data class RootShuffleAction(val enabled: Boolean, val open: () -> Unit)
internal val LocalRootChrome = compositionLocalOf<RootChrome?> { null }

@Composable
internal fun HideRootChrome(enabled: Boolean, selection: Boolean = false) {
    val chrome = LocalRootChrome.current
    val token = remember { Any() }
    DisposableEffect(chrome,enabled,selection) {
        val list = if(selection) chrome?.selection else chrome?.nested
        if(enabled) list?.add(token)
        onDispose { list?.remove(token) }
    }
}

/** A single Activity-level viewport, outside Scaffold's measured content.
 * Its registration and callbacks are live only while the authorized browser exists.
 */
internal class RootViewerSlot(val token:Any,val content:@Composable ()->Unit)
internal val LocalViewerInActivity=compositionLocalOf { false }

@Composable
internal fun RootViewerPortal(content:@Composable ()->Unit) {
    val root=LocalRootChrome.current
    if(root==null) { content();return }
    val token=remember {Any()}
    val latest=rememberUpdatedState(content)
    val slot=remember(token){RootViewerSlot(token){latest.value()}}
    DisposableEffect(root,token) {
        root.viewer=slot
        onDispose {if(root.viewer?.token===token)root.viewer=null}
    }
}
