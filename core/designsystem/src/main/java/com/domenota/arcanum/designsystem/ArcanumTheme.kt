package com.domenota.arcanum.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

object ArcanumColors {
    val Background = Color(0xFF101010)
    val Card = Color(0xFF252525)
    val Secondary = Color(0xFF2B2B2B)
    val Placeholder = Color(0xFF303030)
    val Border = Color(0xFF333333)
    val Accent = Color(0xFFFFC000)
    val Text = Color(0xFFEEEEEE)
    val TextSecondary = Color(0xFFAAAAAA)
    val Error = Color(0xFFFF6B78)
}

@Composable
fun ArcanumTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ArcanumColors.Accent, onPrimary = ArcanumColors.Background,
            primaryContainer = ArcanumColors.Secondary, onPrimaryContainer = ArcanumColors.Accent,
            inversePrimary = ArcanumColors.Accent,
            secondary = ArcanumColors.TextSecondary, onSecondary = ArcanumColors.Background,
            secondaryContainer = ArcanumColors.Secondary, onSecondaryContainer = ArcanumColors.Text,
            tertiary = ArcanumColors.Accent, onTertiary = ArcanumColors.Background,
            tertiaryContainer = ArcanumColors.Secondary, onTertiaryContainer = ArcanumColors.Accent,
            background = ArcanumColors.Background, onBackground = ArcanumColors.Text,
            surface = ArcanumColors.Card, onSurface = ArcanumColors.Text,
            surfaceVariant = ArcanumColors.Secondary, onSurfaceVariant = ArcanumColors.TextSecondary,
            surfaceTint = ArcanumColors.Accent,
            surfaceDim = ArcanumColors.Background, surfaceBright = ArcanumColors.Placeholder,
            surfaceContainerLowest = ArcanumColors.Background,
            surfaceContainerLow = ArcanumColors.Card,
            surfaceContainer = ArcanumColors.Card,
            surfaceContainerHigh = ArcanumColors.Secondary,
            surfaceContainerHighest = ArcanumColors.Placeholder,
            inverseSurface = ArcanumColors.Secondary, inverseOnSurface = ArcanumColors.Text,
            outline = ArcanumColors.Border, outlineVariant = ArcanumColors.Border,
            error = ArcanumColors.Error, onError = ArcanumColors.Background,
            errorContainer = ArcanumColors.Secondary, onErrorContainer = ArcanumColors.Error,
            scrim = Color.Black
        ),
        typography = Typography(
            titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
        ),
        content = { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content) }
    )
}
