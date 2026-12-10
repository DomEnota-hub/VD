package com.domenota.arcanum

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun MovePreflightSummary(check:MovePreflight?){
    val colors=MaterialTheme.colorScheme
    if(check==null){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)
            Text("Проверка доступа…",style=MaterialTheme.typography.bodySmall)
        }
        return
    }
    Surface(shape=MaterialTheme.shapes.medium,color=colors.surfaceVariant){
        Column(Modifier.fillMaxWidth().padding(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                MoveStatus(Icons.Outlined.CheckCircle,"К переносу",check.candidates,colors.primary,Modifier.weight(1f))
                MoveStatus(Icons.Outlined.Lock,"Нужен доступ",check.needsAccess,if(check.needsAccess>0)colors.primary else colors.onSurfaceVariant,Modifier.weight(1f))
                MoveStatus(Icons.Outlined.Warning,"Не поддерж.",check.unsupported,if(check.unsupported>0)colors.error else colors.onSurfaceVariant,Modifier.weight(1f))
            }
            if(check.manual>0)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Icon(Icons.Outlined.Info,null,Modifier.size(16.dp),tint=colors.primary)
                Text("С подтверждением",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                Text(check.manual.toString(),style=MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MoveStatus(icon:ImageVector,label:String,count:Int,tint:Color,modifier:Modifier){
    Column(modifier,horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
            Icon(icon,null,Modifier.size(18.dp),tint=tint)
            Text(count.toString(),style=MaterialTheme.typography.titleMedium,color=tint)
        }
        Text(label,style=MaterialTheme.typography.labelSmall,textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
