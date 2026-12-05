package com.domenota.arcanum

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/** Neutral icon actions, with visible meaning supplied through accessibility semantics. */
@Composable
internal fun CatalogAction(icon:ImageVector,label:String,modifier:Modifier=Modifier,enabled:Boolean=true,
    destructive:Boolean=false,onClick:()->Unit) {
    IconButton(onClick=onClick,modifier=modifier,enabled=enabled) {
        Icon(icon,label,tint=when {
            !enabled->MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=.38f)
            destructive->MaterialTheme.colorScheme.error
            else->MaterialTheme.colorScheme.onSurfaceVariant
        })
    }
}
