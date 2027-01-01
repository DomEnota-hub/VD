package com.domenota.arcanum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.domenota.arcanum.database.MaterialWarningTag

@Composable
internal fun MaterialWarningBadge(modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick, modifier.size(40.dp)) {
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier.size(24.dp).background(colors.surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.PriorityHigh, "Красные теги материала", Modifier.size(18.dp), tint = colors.error)
        }
    }
}

@Composable
internal fun MaterialWarningDialog(tags: List<MaterialWarningTag>, onDismiss: () -> Unit) {
    ProtectedFullscreenWindow(onDismissRequest = onDismiss) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
            val panelHeight = minOf(maxHeight, 360.dp)
            Surface(
                modifier = Modifier.widthIn(max = 320.dp).heightIn(max = panelHeight)
                    .testTag("material_warning_panel"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(Modifier.width(IntrinsicSize.Max).padding(start = 12.dp, end = 4.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PriorityHigh, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        Text("Красные теги", Modifier.weight(1f).padding(start = 4.dp),
                            style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть") }
                    }
                    Column(
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(end = 8.dp)
                            .verticalScroll(rememberScrollState()).testTag("material_warning_names"),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        tags.forEach { Text(it.name, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun warningTagBorder(warning: Boolean): BorderStroke? =
    if (warning) BorderStroke(1.dp, MaterialTheme.colorScheme.error) else null

internal fun Modifier.warningTagIdentity(id: String, warning: Boolean): Modifier =
    if (warning) testTag("warning_tag_" + id) else this
