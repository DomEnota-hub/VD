package com.domenota.arcanum

import androidx.compose.foundation.background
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
    ArcanumAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Красные теги") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach { Text(it.name) }
            }
        },
        confirmButton = { SecondaryAction(onClick = onDismiss) { Text("Закрыть") } },
    )
}
