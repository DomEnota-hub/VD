package com.domenota.arcanum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp

/** Measures the actions first so long headings and forms cannot cover them. */
@Composable
internal fun DialogViewport(
    modifier: Modifier = Modifier,
    fillBody: Boolean = false,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { header() }
            Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { body() }
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { footer() }
        },
    ) { slots, constraints ->
        val loose = constraints.copy(minHeight = 0)
        val actions = slots[2].measure(loose)
        val remaining = (constraints.maxHeight - actions.height).coerceAtLeast(0)
        val spacing = minOf(8.dp.roundToPx(), remaining / 12)
        val maxTitle = (remaining - spacing * 2) / 2
        // If a heading would be clipped to less than one line, give its
        // space to the fields until the keyboard or split-screen is dismissed.
        val title = slots[0].measure(loose.copy(maxHeight = if (maxTitle < 32.dp.roundToPx()) 0 else maxTitle))
        val headerGap = if (title.height > 0) spacing else 0
        val bodyHeight = (remaining - title.height - headerGap - spacing).coerceAtLeast(0)
        val fields = slots[1].measure(loose.copy(
            minHeight = if (fillBody) bodyHeight else 0,
            maxHeight = bodyHeight,
        ))
        val occupied = title.height + fields.height + actions.height + headerGap + spacing
        val height = occupied.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(constraints.maxWidth, height) {
            title.placeRelative(0, 0)
            fields.placeRelative(0, title.height + headerGap)
            actions.placeRelative(0, height - actions.height)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DialogActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}
