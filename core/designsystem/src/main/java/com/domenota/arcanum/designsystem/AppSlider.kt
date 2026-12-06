package com.domenota.arcanum.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min

// UI-001: Material input/semantics only. Both native drawing slots are empty.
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
) {
    val color = activeColor.copy(alpha = if (enabled) 1f else .4f)
    val fraction = ((value - valueRange.start) /
        (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f,1f)
    Box(modifier,contentAlignment=Alignment.Center) {
        Slider(
            value=value,onValueChange=onValueChange,modifier=Modifier.fillMaxWidth(),
            enabled=enabled,valueRange=valueRange,onValueChangeFinished=onValueChangeFinished,
            thumb={Box(Modifier.size(12.dp))},
            track={Box(Modifier.fillMaxWidth().height(12.dp))},
        )
        Canvas(Modifier.matchParentSize()) {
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
