package com.domenota.arcanum.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape

object ArcanumColors {
    val Background = Color(0xFF111216)
    val Card = Color(0xFF1B1C20)
    val Secondary = Color(0xFF24252B)
    val Placeholder = Color(0xFF303138)
    val Border = Color(0xFF34353D)
    val Accent = Color(0xFFE8BC65)
    val Text = Color(0xFFF0F0F2)
    val TextSecondary = Color(0xFFA6A7B0)
    val Error = Color(0xFFE89B98)
}

@Composable
fun ArcanumTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ArcanumColors.Accent, onPrimary = ArcanumColors.Background,
            primaryContainer = Color(0xFF342B1E), onPrimaryContainer = ArcanumColors.Accent,
            inversePrimary = ArcanumColors.Accent,
            secondary = ArcanumColors.TextSecondary, onSecondary = ArcanumColors.Background,
            secondaryContainer = Color(0xFF342B1E), onSecondaryContainer = ArcanumColors.Accent,
            tertiary = ArcanumColors.Accent, onTertiary = ArcanumColors.Background,
            tertiaryContainer = ArcanumColors.Secondary, onTertiaryContainer = ArcanumColors.Accent,
            background = ArcanumColors.Background, onBackground = ArcanumColors.Text,
            surface = ArcanumColors.Card, onSurface = ArcanumColors.Text,
            surfaceVariant = ArcanumColors.Secondary, onSurfaceVariant = ArcanumColors.TextSecondary,
            surfaceTint = Color.Transparent,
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
        shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(13.dp), large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp)),
        typography = Typography(
            titleLarge = TextStyle(fontSize = 23.sp, lineHeight = 29.sp,fontWeight=FontWeight.Medium),
            titleMedium = TextStyle(fontSize=17.sp,lineHeight=23.sp,fontWeight=FontWeight.Medium),
            titleSmall = TextStyle(fontSize=14.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium),
            labelLarge = TextStyle(fontSize=13.sp,lineHeight=18.sp,fontWeight=FontWeight.Medium),
            labelMedium = TextStyle(fontSize=12.sp,lineHeight=16.sp,fontWeight=FontWeight.Medium),
            labelSmall = TextStyle(fontSize=11.sp,lineHeight=15.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
        ),
        content = { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content) }
    )
}
