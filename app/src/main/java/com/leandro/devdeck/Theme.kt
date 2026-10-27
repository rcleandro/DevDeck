package com.leandro.devdeck

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Bg = Color(0xFF0A0E1F)
    val BgEnd = Color(0xFF111936)
    val Card = Color(0xFF151C36)
    val Stroke = Color(0x14FFFFFF)
    val Cyan = Color(0xFF22D3EE)
    val Violet = Color(0xFF8B5CF6)
    val Indigo = Color(0xFF6340E8)
    val Green = Color(0xFF34D399)
    val Red = Color(0xFFF87171)
    val Amber = Color(0xFFFBBF24)
    val Text = Color(0xFFE8ECF8)
    val Muted = Color(0xFF8A93B2)
}

// Dark only, on purpose: the glow of the switch is the design.
@Composable
fun DeckTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Palette.Cyan,
        onPrimary = Palette.Bg,
        secondary = Palette.Violet,
        secondaryContainer = Palette.Cyan.copy(alpha = 0.18f),
        onSecondaryContainer = Palette.Cyan,
        background = Palette.Bg,
        onBackground = Palette.Text,
        surface = Palette.Card,
        onSurface = Palette.Text,
        onSurfaceVariant = Palette.Muted,
        outline = Color(0x33FFFFFF),
        outlineVariant = Palette.Stroke,
    ),
    content = content,
)
