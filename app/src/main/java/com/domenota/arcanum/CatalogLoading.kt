package com.domenota.arcanum

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable private fun motionAllowed():Boolean {
    val context=LocalContext.current
    return remember(context){runCatching{android.provider.Settings.Global.getFloat(context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f}.getOrDefault(true)}
}
@Composable internal fun StartupBrandLoading(modifier:Modifier=Modifier) {
    val animated=motionAllowed()
    val pulse=if(animated)rememberInfiniteTransition(label="brand").animateFloat(.65f,1f,
        infiniteRepeatable(tween(1100,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="pulse").value else 1f
    Box(modifier,contentAlignment=Alignment.Center) {
        Box(Modifier.size(116.dp).graphicsLayer{alpha=.14f*pulse;scaleX=.9f+.1f*pulse;scaleY=scaleX}
            .background(MaterialTheme.colorScheme.primary,CircleShape))
        Image(painterResource(R.drawable.arcanum_logo),"Arcanum",Modifier.size(86.dp).clip(CircleShape))
    }
}
@Composable internal fun CatalogLoadingSkeleton(columns:Int,feed:Boolean,modifier:Modifier=Modifier) {
    var visible by remember{mutableStateOf(false)}
    LaunchedEffect(Unit){delay(150);visible=true}
    Box(modifier) {
        if(visible) {
            val motion=motionAllowed()
            val phase=if(motion)rememberInfiniteTransition(label="catalog").animateFloat(0f,1f,
                infiniteRepeatable(tween(1350),RepeatMode.Reverse),label="shimmer").value else 0f
            val base=MaterialTheme.colorScheme.surfaceVariant
            val highlight=MaterialTheme.colorScheme.onSurface.copy(alpha=.055f+.035f*phase)
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                repeat(if(feed)3 else 4) {
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        repeat(if(feed)1 else columns) {
                            Box(Modifier.weight(1f).aspectRatio(if(feed)1.78f else 1.6f)
                                .background(Brush.horizontalGradient(listOf(base,highlight,base)),RoundedCornerShape(14.dp)))
                        }
                    }
                }
            }
        }
    }
}
