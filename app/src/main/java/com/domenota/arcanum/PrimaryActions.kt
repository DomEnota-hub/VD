package com.domenota.arcanum

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One affirmative action style; disabled/validation state is owned by the caller. */
@Composable
internal fun PrimaryAction(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,
    destructive:Boolean=false,content:@Composable RowScope.()->Unit) {
    val colors=MaterialTheme.colorScheme
    Button(onClick=onClick,modifier=modifier.heightIn(min=48.dp),enabled=enabled,
        shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.buttonColors(
            containerColor=if(destructive)colors.error else colors.primary,
            contentColor=if(destructive)colors.onError else colors.onPrimary,
            disabledContainerColor=colors.onSurface.copy(alpha=.12f),
            disabledContentColor=colors.onSurface.copy(alpha=.38f)),content=content)
}
@Composable
internal fun SecondaryAction(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,
    content:@Composable RowScope.()->Unit) {
    TextButton(onClick=onClick,modifier=modifier.heightIn(min=48.dp),enabled=enabled,
        colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.onSurfaceVariant),content=content)
}
