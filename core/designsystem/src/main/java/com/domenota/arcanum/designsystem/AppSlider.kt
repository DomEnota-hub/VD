package com.domenota.arcanum.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

// UI-001: ML round thumb and continuous thin track. No default handle.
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
    Slider(
        value = value, onValueChange = onValueChange, modifier = modifier,
        enabled = enabled, valueRange = valueRange, onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(12.dp).background(color, CircleShape)) },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val fraction = ((state.value - valueRange.start) /
                    (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f, 1f)
                val from = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 0f else size.width
                val to = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) size.width else 0f
                drawLine(inactiveColor, Offset(from, size.height / 2), Offset(to, size.height / 2),
                    strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                if (fraction > 0f) drawLine(color, Offset(from, size.height / 2),
                    Offset(from + (to - from) * fraction, size.height / 2),
                    strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            }
        },
    )
}
