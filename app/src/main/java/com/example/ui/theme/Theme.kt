package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TourBondExtendedColors(
    val glassSurface: Color,
    val glassBorder: Color,
    val glassTint: Color,
    val refundText: Color,
    val refundContainer: Color,
    val dueText: Color,
    val dueContainer: Color,
    val inactiveText: Color,
    val inactiveContainer: Color,
    val deepHeroStart: Color,
    val deepHeroEnd: Color,
)

val LocalTourBondColors = staticCompositionLocalOf {
    TourBondExtendedColors(
        glassSurface = GlassSurfaceLight,
        glassBorder = GlassBorderLight,
        glassTint = GlassEmeraldTint,
        refundText = RefundGreen,
        refundContainer = RefundContainer,
        dueText = DueAmber,
        dueContainer = DueContainer,
        inactiveText = InactiveGray,
        inactiveContainer = InactiveContainer,
        deepHeroStart = DeepEmerald,
        deepHeroEnd = EmeraldRich,
    )
}

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = DeepEmerald,
    secondary = DeepEmerald,
    onSecondary = Color.White,
    secondaryContainer = EmeraldWhisper,
    onSecondaryContainer = DeepEmerald,
    tertiary = DueAmber,
    onTertiary = Color.White,
    tertiaryContainer = DueContainer,
    onTertiaryContainer = Color(0xFF78350F),
    background = IvoryBackground,
    onBackground = SlateInk,
    surface = IvoryCard,
    onSurface = SlateInk,
    surfaceVariant = IvorySurface,
    onSurfaceVariant = MutedSlate,
    outline = SubtleOutline,
    error = DangerCoral,
    onError = Color.White,
    errorContainer = DangerContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkEmeraldPrimary,
    onPrimary = DeepEmerald,
    primaryContainer = DarkEmeraldContainer,
    onPrimaryContainer = EmeraldSoft,
    secondary = MintAccent,
    onSecondary = DeepEmerald,
    secondaryContainer = DarkForestCard,
    onSecondaryContainer = DarkIvoryText,
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF78350F),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = DarkForestBackground,
    onBackground = DarkIvoryText,
    surface = DarkForestSurface,
    onSurface = DarkIvoryText,
    surfaceVariant = DarkForestCard,
    onSurfaceVariant = DarkMutedText,
    outline = Color(0xFF284D3E),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

val TourBondShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun TourBondTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) {
        TourBondExtendedColors(
            glassSurface = DarkGlassSurface,
            glassBorder = DarkGlassBorder,
            glassTint = Color(0x1F34D399),
            refundText = MintAccent,
            refundContainer = Color(0xFF064E3B),
            dueText = Color(0xFFFBBF24),
            dueContainer = Color(0xFF451A03),
            inactiveText = DarkMutedText,
            inactiveContainer = Color(0xFF1F382E),
            deepHeroStart = Color(0xFF043A2C),
            deepHeroEnd = Color(0xFF095944),
        )
    } else {
        TourBondExtendedColors(
            glassSurface = GlassSurfaceLight,
            glassBorder = GlassBorderLight,
            glassTint = GlassEmeraldTint,
            refundText = RefundGreen,
            refundContainer = RefundContainer,
            dueText = DueAmber,
            dueContainer = DueContainer,
            inactiveText = InactiveGray,
            inactiveContainer = InactiveContainer,
            deepHeroStart = DeepEmerald,
            deepHeroEnd = EmeraldRich,
        )
    }

    CompositionLocalProvider(LocalTourBondColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = TourBondTypography,
            shapes = TourBondShapes,
            content = content,
        )
    }
}
