package com.domenota.arcanum

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
internal fun compactLandscapeViewport():Boolean {
    val config=LocalConfiguration.current
    return config.screenWidthDp >= 480 && config.screenWidthDp > config.screenHeightDp && config.screenHeightDp < 480
}

internal fun landscapeGridColumns(preferred:Int,widthDp:Int,compact:Boolean):Int {
    if(!compact)return preferred
    val scale=(widthDp / 400f).coerceAtLeast(1f)
    return (preferred*scale+0.5f).toInt().coerceIn(preferred,8)
}
