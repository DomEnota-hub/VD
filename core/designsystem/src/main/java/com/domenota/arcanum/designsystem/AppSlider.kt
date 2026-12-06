package com.domenota.arcanum.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min

// UI-001: Material input/semantics by default; the player may use an explicit touch band.
// One Canvas owns the complete visual geometry, including the round thumb.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f),
    fullBandInput: Boolean = false,
    onValueChangeCancelled: (() -> Unit)? = null,
) {
    val color = activeColor.copy(alpha = if (enabled) 1f else .4f)
    val fraction = ((value - valueRange.start) /
        (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f,1f)
    val latestChange by rememberUpdatedState(onValueChange)
    val latestFinish by rememberUpdatedState(onValueChangeFinished)
    val latestCancel by rememberUpdatedState(onValueChangeCancelled)
    val direction=LocalLayoutDirection.current
    Box(if(fullBandInput)modifier.height(48.dp) else modifier,contentAlignment=Alignment.Center) {
        if(!fullBandInput)Slider(
            value=value,onValueChange=onValueChange,modifier=Modifier.fillMaxWidth(),
            enabled=enabled,valueRange=valueRange,onValueChangeFinished=onValueChangeFinished,
            thumb={Box(Modifier.size(12.dp))},
            track={Box(Modifier.fillMaxWidth().height(12.dp))},
        )
        // Only the visible timeline uses this hit path. Ownership is established
        // by the first down; movement outside the band does not transfer it.
        val band=if(fullBandInput) Modifier.semantics {
            progressBarRangeInfo=ProgressBarRangeInfo(value.coerceIn(valueRange.start,valueRange.endInclusive),valueRange)
            if(!enabled)disabled() else setProgress { requested ->
                latestChange(requested.coerceIn(valueRange.start,valueRange.endInclusive))
                latestFinish?.invoke()
                true
            }
        }.then(if(enabled)Modifier.pointerInput(valueRange,direction) {
            fun valueAt(x:Float):Float {
                val radius=min(6.dp.toPx(),min(size.width.toFloat(),size.height.toFloat())/2f)
                val travel=(size.width-2f*radius).coerceAtLeast(1f)
                val ltr=((x-radius)/travel).coerceIn(0f,1f)
                val position=if(direction==LayoutDirection.Ltr)ltr else 1f-ltr
                return valueRange.start+position*(valueRange.endInclusive-valueRange.start)
            }
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=true)
                if(down.position.x !in 0f..size.width.toFloat() ||
                    down.position.y !in 0f..size.height.toFloat())return@awaitEachGesture
                down.consume()
                var committed=false
                try {
                    latestChange(valueAt(down.position.x))
                    while(true){
                        val event=awaitPointerEvent()
                        val change=event.changes.firstOrNull{it.id==down.id} ?: break
                        if(change.isConsumed)break
                        change.consume()
                        latestChange(valueAt(change.position.x))
                        if(!change.pressed){
                            committed=true
                            latestFinish?.invoke()
                            break
                        }
                    }
                }finally{
                    if(!committed)latestCancel?.invoke()
                }
            }
        } else Modifier) else Modifier
        Canvas(Modifier.matchParentSize().then(band)) {
            val radius=min(6.dp.toPx(),min(size.width,size.height)/2f)
            val left=radius
            val right=size.width-radius
            val from=if(layoutDirection==LayoutDirection.Ltr)left else right
            val to=if(layoutDirection==LayoutDirection.Ltr)right else left
            val centerY=size.height/2f
            val x=from+(to-from)*fraction
            val center=Offset(x,centerY)
            drawLine(inactiveColor,Offset(from,centerY),Offset(to,centerY),
                strokeWidth=4.dp.toPx(),cap=StrokeCap.Round)
            if(fraction>0f)drawLine(color,Offset(from,centerY),center,
                strokeWidth=4.dp.toPx(),cap=StrokeCap.Round)
            drawCircle(color,radius,center)
        }
    }
}
