package com.domenota.arcanum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

internal data class ArcanumNotice(val id:Long,val text:String,val error:Boolean)
internal class ArcanumNotices {
    private var seq=0L
    var current by mutableStateOf<ArcanumNotice?>(null);private set
    var previous by mutableStateOf<ArcanumNotice?>(null);private set
    fun show(text:String,error:Boolean=false){previous=current;current=ArcanumNotice(++seq,text,error)}
    fun clear(){current=null;previous=null}
    fun dismiss(id:Long){if(current?.id==id){current=null;previous=null}}
    fun retire(id:Long){if(previous?.id==id)previous=null}
}
internal val LocalArcanumNotices=compositionLocalOf<ArcanumNotices?>{null}
@Composable internal fun BoxScope.ArcanumNoticeHost(state:ArcanumNotices){
    val current=state.current
    val previous=state.previous
    Box(Modifier.align(Alignment.BottomCenter).zIndex(10f).fillMaxWidth().safeDrawingPadding().imePadding().padding(horizontal=16.dp,vertical=18.dp),contentAlignment=Alignment.BottomCenter){
        previous?.let{old->key(old.id){
            val transition=remember{Animatable(0f)}
            LaunchedEffect(old.id){transition.animateTo(1f,tween(260));state.retire(old.id)}
            NoticeCard(old,Modifier.offset(y=(-58*transition.value).dp).alpha(1f-transition.value))
        }}
        current?.let{active->key(active.id){
            val entrance=remember{Animatable(0f)}
            LaunchedEffect(active.id){entrance.animateTo(1f,tween(170));delay(if(active.error)4200L else 2400L);entrance.animateTo(0f,tween(180));state.dismiss(active.id)}
            NoticeCard(active,Modifier.offset(y=(12*(1f-entrance.value)).dp).alpha(entrance.value),onDismiss={state.dismiss(active.id)})
        }}
    }
}
@Composable private fun NoticeCard(value:ArcanumNotice,modifier:Modifier,onDismiss:(()->Unit)?=null){
    if(value.error){ErrorNotice(value.text,modifier.widthIn(max=420.dp),onDismiss);return}
    Surface(modifier.widthIn(max=420.dp).fillMaxWidth(),shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceVariant,shadowElevation=4.dp){
        Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(if(value.error)Icons.Outlined.Info else Icons.Outlined.CheckCircle,null,tint=if(value.error)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text(value.text,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(onDismiss!=null)IconButton(onClick=onDismiss,modifier=Modifier.size(40.dp)){Icon(Icons.Outlined.Close,"Закрыть уведомление",tint=MaterialTheme.colorScheme.onSurfaceVariant)}
        }
    }
}
