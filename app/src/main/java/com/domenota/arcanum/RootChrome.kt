package com.domenota.arcanum

import androidx.compose.runtime.*

internal class RootChrome {
    val nested = mutableStateListOf<Any>()
    val selection = mutableStateListOf<Any>()
    val selecting: Boolean get() = selection.isNotEmpty()
    val hidden: Boolean get() = selecting || nested.isNotEmpty()
}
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
