package com.domenota.arcanum

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.People
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

// Owner-approved tag icon no. 2. Tint belongs to the calling surface.
internal val ArcanumTagIcon: ImageVector by lazy {
    ImageVector.Builder("ArcanumTag", 24.dp, 24.dp, 48f, 48f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 3.2f,
            strokeLineCap = StrokeCap.Round) {
            moveTo(19f, 8f); lineTo(10f, 40f)
            moveTo(34f, 8f); lineTo(25f, 40f)
            moveTo(8f, 17f); lineTo(42f, 17f)
            moveTo(4f, 30f); lineTo(38f, 30f)
        }
    }.build()
}

internal fun directoryIcon(kind: String): ImageVector = when (kind) {
    "TAG" -> ArcanumTagIcon
    "PERSON" -> Icons.Outlined.People
    "COLLECTION" -> Icons.Outlined.Collections
    else -> Icons.Outlined.Folder
}
