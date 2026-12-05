package com.domenota.arcanum
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** ML circular selection mark; the surrounding card keeps its existing bounds. */
@Composable internal fun MaterialSelectionMark(selected:Boolean,modifier:Modifier=Modifier,
    enabled:Boolean=true,onClick:()->Unit) {
    Box(modifier.size(42.dp).toggleable(value=selected,enabled=enabled,role=Role.Checkbox,onValueChange={onClick()}),
        contentAlignment=Alignment.Center) {
        val accent=MaterialTheme.colorScheme.primary
        Box(Modifier.size(24.dp).background(if(selected)accent else Color.Black.copy(alpha=.42f),CircleShape)
            .border(1.7.dp,if(selected)accent else Color.White,CircleShape),contentAlignment=Alignment.Center) {
            if(selected)Icon(Icons.Default.Check,null,Modifier.size(17.dp),tint=MaterialTheme.colorScheme.onPrimary)
        }
    }
}
