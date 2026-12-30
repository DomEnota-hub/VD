package com.domenota.arcanum

import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView

internal fun isWideViewport(width:Int,height:Int):Boolean = width>0 && height>0 && width>height

/** Observe the actual root layout, not the locale-wrapped resource configuration.
 * The Activity handles rotation without recreation. Dialogs have their own root. */
@Composable
internal fun measuredViewport():Pair<Int,Int> {
    val root=LocalView.current.rootView
    val config=LocalConfiguration.current
    val density=LocalDensity.current.density
    var pixels by remember(root){mutableStateOf(root.width to root.height)}
    DisposableEffect(root){
        val listener=View.OnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
            pixels=v.width to v.height
        }
        root.addOnLayoutChangeListener(listener)
        pixels=root.width to root.height
        onDispose{root.removeOnLayoutChangeListener(listener)}
    }
    return if(pixels.first>0 && pixels.second>0)
        (pixels.first/density).toInt() to (pixels.second/density).toInt()
    else config.screenWidthDp to config.screenHeightDp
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
