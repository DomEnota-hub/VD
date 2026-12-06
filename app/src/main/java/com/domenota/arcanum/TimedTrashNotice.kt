package com.domenota.arcanum

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun TimedTrashNotice(message:String,epoch:Int,enabled:Boolean,onUndo:()->Unit,onDismiss:()->Unit){
    val accessibility=LocalAccessibilityManager.current
    val timeout=remember(epoch,accessibility){
        accessibility?.calculateRecommendedTimeoutMillis(3000L,containsIcons=true,containsText=true,containsControls=true) ?: 3000L
    }.coerceAtLeast(3000L)
    var remaining by remember(epoch,timeout){mutableLongStateOf(timeout)}
    var consumed by remember(epoch){mutableStateOf(false)}
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(epoch,enabled,consumed){
        if(!enabled || consumed)return@LaunchedEffect
        var last=SystemClock.elapsedRealtime()
        while(remaining>0){
            delay(40)
            val now=SystemClock.elapsedRealtime()
            remaining=(remaining-(now-last).coerceAtLeast(0)).coerceAtLeast(0)
            last=now
        }
        if(!consumed){consumed=true;dismiss()}
    }
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant){
        Row(Modifier.padding(start=10.dp,end=2.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(28.dp),contentAlignment=Alignment.Center){
                CircularProgressIndicator(progress={remaining.toFloat()/timeout.toFloat()},modifier=Modifier.fillMaxSize(),strokeWidth=2.dp,
                    color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.outlineVariant)
                Text(((remaining+999)/1000).toString(),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(8.dp))
            Text(message,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
            TextButton(enabled=enabled && !consumed,onClick={consumed=true;onUndo()},contentPadding=PaddingValues(horizontal=6.dp)){Text("Отменить")}
            IconButton(enabled=enabled && !consumed,onClick={consumed=true;onDismiss()}){Icon(Icons.Default.Close,"Закрыть уведомление")}
        }
    }
}
