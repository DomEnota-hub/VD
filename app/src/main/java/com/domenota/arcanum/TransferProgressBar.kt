package com.domenota.arcanum

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Continuous determinate track; no stop dot, split track or fake progress. */
@Composable
internal fun TransferProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    val progress=if(fraction.isFinite())fraction.coerceIn(0f,1f) else 0f
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha=.20f))
        .semantics { progressBarRangeInfo=ProgressBarRangeInfo(progress,0f..1f) }) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.primary))
    }
}
