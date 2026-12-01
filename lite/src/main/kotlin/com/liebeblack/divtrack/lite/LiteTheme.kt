package com.liebeblack.divtrack.lite

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Tema propio de Lite: los mismos tokens de marca que la app completa (menta, obsidiana,
 * crema) sin cargar con la personalización de la beta. Claro y oscuro siguen al sistema.
 */
private val LiteDarkColors = darkColorScheme(
    primary = Color(0xFF39F0A5),
    onPrimary = Color(0xFF06130D),
    primaryContainer = Color(0xFF0D2D20),
    onPrimaryContainer = Color(0xFFE9FFF4),
    secondary = Color(0xFF9BE7C4),
    onSecondary = Color(0xFF06130D),
    tertiary = Color(0xFFFFC24B),
    onTertiary = Color(0xFF1A1204),
    background = Color(0xFF070B09),
    onBackground = Color(0xFFF1F5F2),
    surface = Color(0xFF070B09),
    onSurface = Color(0xFFF1F5F2),
    surfaceVariant = Color(0xFF101713),
    onSurfaceVariant = Color(0xFFA8B5AE),
    surfaceContainer = Color(0xFF101713),
    surfaceContainerHigh = Color(0xFF16211B),
    outline = Color(0xFF397653),
    outlineVariant = Color(0xFF223129),
    error = Color(0xFFFF6B6B),
    surfaceTint = Color.Transparent,
)

private val LiteLightColors = lightColorScheme(
    primary = Color(0xFF06633F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBDD),
    onPrimaryContainer = Color(0xFF082018),
    secondary = Color(0xFF06633F),
    onSecondary = Color.White,
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    background = Color(0xFFF7F5EF),
    onBackground = Color(0xFF17201A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17201A),
    surfaceVariant = Color(0xFFEDEAE2),
    onSurfaceVariant = Color(0xFF4A544C),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1EEE6),
    outline = Color(0xFF5D6B61),
    outlineVariant = Color(0xFFDBD6CA),
    error = Color(0xFFB3261E),
    surfaceTint = Color.Transparent,
)

@Composable
fun LiteTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) LiteDarkColors else LiteLightColors,
        content = content,
    )
}
