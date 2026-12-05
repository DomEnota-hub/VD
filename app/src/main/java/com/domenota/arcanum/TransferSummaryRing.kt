package com.domenota.arcanum
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun TransferSummaryRing(fraction:Float?,completed:Boolean,label:String,detail:String) {
    Column(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(112.dp),contentAlignment=Alignment.Center) {
            if(fraction==null) CircularProgressIndicator(Modifier.fillMaxSize(),strokeWidth=4.dp)
            else CircularProgressIndicator(progress={fraction.coerceIn(0f,1f)},modifier=Modifier.fillMaxSize(),strokeWidth=4.dp)
            if(completed)Icon(Icons.Outlined.Check,null,Modifier.size(40.dp),tint=MaterialTheme.colorScheme.primary)
            else Column(horizontalAlignment=Alignment.CenterHorizontally) {
                if(fraction!=null)Text("${(fraction.coerceIn(0f,1f)*100).toInt()}%",style=MaterialTheme.typography.headlineSmall)
                Text(detail,style=MaterialTheme.typography.labelSmall,maxLines=1)
            }
        }
        Text(label,style=MaterialTheme.typography.titleMedium)
        if(completed)Text(detail,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
