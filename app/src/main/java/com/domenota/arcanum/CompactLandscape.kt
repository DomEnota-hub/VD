package com.domenota.arcanum

import android.view.View
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView

internal fun isWideViewport(width:Int,height:Int):Boolean = width>0 && height>0 && width>height

internal data class HostViewport(val root: View, val size: IntSize)

internal val LocalHostViewport = compositionLocalOf<HostViewport?> { null }

/** Track the Activity root across configChanges, including while a nested dialog is open. */
@Composable
internal fun currentHostViewport(): HostViewport {
    LocalHostViewport.current?.let { return it }
    val root = LocalView.current.rootView
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    var measured by remember(root) { mutableStateOf(IntSize(root.width, root.height)) }
    DisposableEffect(root) {
        val listener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            measured = IntSize(view.width, view.height)
        }
        root.addOnLayoutChangeListener(listener)
        measured = IntSize(root.width, root.height)
        onDispose { root.removeOnLayoutChangeListener(listener) }
    }
    val fallback = with(density) {
        IntSize((config.screenWidthDp * this.density).toInt(), (config.screenHeightDp * this.density).toInt())
    }
    return HostViewport(root, if (measured.width > 0 && measured.height > 0) measured else fallback)
}

@Composable
internal fun ProvideHostViewport(content: @Composable () -> Unit) {
    val viewport = currentHostViewport()
    CompositionLocalProvider(LocalHostViewport provides viewport, content = content)
}

@Composable
internal fun measuredViewport(): Pair<Int, Int> {
    val size = currentHostViewport().size
    val density = LocalDensity.current.density
    return (size.width / density).toInt() to (size.height / density).toInt()
}

@Composable
internal fun compactLandscapeViewport():Boolean {
    val (width,height)=measuredViewport()
    return isWideViewport(width,height)
}

internal fun landscapeGridColumns(preferred:Int,widthDp:Int,compact:Boolean):Int {
    if(!compact)return preferred
    val scale=(widthDp / 400f).coerceAtLeast(1f)
    return (preferred*scale+0.5f).toInt().coerceIn(preferred,8)
}
