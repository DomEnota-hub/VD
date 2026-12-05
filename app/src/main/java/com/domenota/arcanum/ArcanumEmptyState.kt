package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun ArcanumEmptyState(title: String,description: String,icon: ImageVector,
    actionLabel: String?=null,onAction: ()->Unit={}) {
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface) {
            Box(Modifier.size(56.dp),contentAlignment=Alignment.Center) {
                Icon(icon,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(26.dp))
            }
        }
        Text(title,style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center)
        if(description.isNotBlank())Text(description,style=MaterialTheme.typography.bodySmall,
            color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        if(actionLabel!=null)Button(onClick=onAction,shape=RoundedCornerShape(10.dp)) {Text(actionLabel)}
    }
}
