package com.liebeblack.divtrack.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.liebeblack.divtrack.domain.model.ThemeMode

/**
 * Colores que Material 3 no cubre: semántica de mercado y acentos por fuente.
 * Se exponen por `CompositionLocal` para que no haga falta pasar colores por parámetro
 * a cada componente (menos parámetros = menos recomposiciones).
 */
@Immutable
data class DivTrackColors(
    val trendUp: Color,
    val trendDown: Color,
    val trendFlat: Color,
    val officialAccent: Color,
    val officialSurface: Color,
    val officialBorder: Color,
    val parallelAccent: Color,
    val parallelMuted: Color,
)

private val DarkColorScheme = darkColorScheme(
    primary = Mint,
    onPrimary = Obsidian,
    primaryContainer = MintDeep,
    onPrimaryContainer = Obsidian,
    secondary = MintDeep,
    onSecondary = Obsidian,
    secondaryContainer = Color(0xFF124A34),
    onSecondaryContainer = CloudWhite,
    tertiary = Amber,
    onTertiary = Obsidian,
    background = Obsidian,
    onBackground = Frost,
    surface = Obsidian,
    onSurface = Frost,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = ObsidianMuted,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = Color(0xFF153B2A),
    surfaceContainerLow = Obsidian,
    surfaceContainerLowest = Obsidian,
    outline = Color(0xFF397653),
    outlineVariant = ObsidianBorder,
    error = TrendDown,
    onError = CloudWhite,
    // El tinte M3 tiñe las superficies planas al elevarse: ensucia el look
    // "terminal financiera" de superficies planas con borde. Desactivado.
    surfaceTint = Color.Transparent,
)

private val LightColorScheme = lightColorScheme(
    primary = MintContrast,
    onPrimary = CloudWhite,
    primaryContainer = Mint,
    onPrimaryContainer = Obsidian,
    secondary = MintContrast,
    onSecondary = CloudWhite,
    secondaryContainer = Color(0xFFCDEBDD),
    onSecondaryContainer = Color(0xFF0B2A1E),
    // Ámbar oscuro en terciario: es el color que pinta avisos de dato rancio como TEXTO
    // en modo claro, y el ámbar brillante sobre blanco no llegaba al contraste mínimo.
    tertiary = AmberDeep,
    onTertiary = CloudWhite,
    // Lienzo crema cálido: conserva una separación visible con las superficies de tarjeta
    // sin el tinte azulado del esquema neutro.
    background = CloudCanvas,
    onBackground = SlateText,
    surface = CloudSurface,
    onSurface = SlateText,
    surfaceVariant = CloudShade,
    onSurfaceVariant = Color(0xFF4A544C),
    surfaceContainer = CloudSurface,
    surfaceContainerHigh = CloudWhite,
    surfaceContainerLow = CloudShade,
    surfaceContainerLowest = CloudWhite,
    // `outline` es el borde de los campos de texto: necesita 3:1 sobre el fondo para que
    // el control se localice. `outlineVariant` queda para separadores decorativos.
    outline = OutlineLight,
    outlineVariant = CloudBorder,
    error = TrendDownDeep,
    onError = CloudWhite,
    surfaceTint = Color.Transparent,
)

private val DarkExtraColors = DivTrackColors(
    trendUp = TrendUp,
    trendDown = TrendDown,
    trendFlat = TrendFlat,
    officialAccent = OfficialAccent,
    officialSurface = Color(0xFF0D2D20),
    officialBorder = Color(0xFF39F0A5),
    parallelAccent = ParallelAccent,
    parallelMuted = ParallelMutedDark,
)

private val LightExtraColors = DivTrackColors(
    // Variante *Deep* de cada token semántico: son color de TEXTO (variación %) en claro,
    // y los brillantes no alcanzan el contraste AA sobre blanco (el verde da 2,2:1).
    trendUp = TrendUpDeep,
    trendDown = TrendDownDeep,
    trendFlat = TrendFlatDeep,
    officialAccent = MintContrast,
    officialSurface = Color(0xFFEAF4E8),
    officialBorder = MintContrast,
    parallelAccent = Amber,
    parallelMuted = ParallelMutedLight,
)

// El paralelo conserva su acento ámbar en selectores, pero las tarjetas usan un tono
// topo de bajo contraste para que la tasa oficial mantenga el foco en el dashboard.

val LocalDivTrackColors = staticCompositionLocalOf { DarkExtraColors }

/** Radios más generosos para la piel beta: el mismo lenguaje, con más aire. */
private val BetaShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

/**
 * Negro puro para OLED: el fondo y las superficies de apoyo pasan a #000000/#070707.
 * Los textos y acentos no cambian, así que el contraste se mantiene.
 */
private fun ColorScheme.withOledBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF050505),
    surfaceContainer = Color(0xFF080808),
    surfaceContainerHigh = Color(0xFF101010),
    surfaceContainerHighest = Color(0xFF161616),
)

/** Acceso al tema extendido: `DivTrackThemeTokens.colors.trendUp`. */
object DivTrackThemeTokens {
    val colors: DivTrackColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDivTrackColors.current

}

/**
 * Tema único de la app. `dynamicColor` se deja fuera a propósito: la identidad visual es
 * parte del producto, no del wallpaper del usuario.
 *
 * [themeMode] viene de DataStore, así que el modo claro/oscuro es dinámico de verdad:
 * cambia al instante cuando el usuario lo toca en los ajustes.
 */
@Composable
fun DivTrackTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    appearance: BetaAppearance = BetaAppearance.Disabled,
    content: @Composable () -> Unit,
) {
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val baseColorScheme = if (isDarkTheme) DarkColorScheme else LightColorScheme
    val colorScheme = if (appearance.enabled && appearance.oledBlack && isDarkTheme) {
        baseColorScheme.withOledBlack()
    } else {
        baseColorScheme
    }
    val extraColors = if (isDarkTheme) DarkExtraColors else LightExtraColors

    // La escala de la beta se aplica al `fontScale` de la densidad: crece el texto, no los dp,
    // así los márgenes y las áreas táctiles conservan su tamaño.
    val density = LocalDensity.current
    // `Density` no es un data class: comparar por identidad haría que cualquier recomposición
    // del tema creara un objeto "distinto" e invalidara a TODOS los lectores de densidad del
    // árbol (cada Text, cada dp). Memorizarlo mantiene la misma instancia mientras la escala
    // no cambie, y así el cambio de un texto no repinta la app entera.
    val effectiveDensity = remember(density, appearance.enabled, appearance.textScale) {
        if (appearance.enabled && appearance.textScale != 1f) {
            Density(density.density, density.fontScale * appearance.textScale)
        } else {
            density
        }
    }

    CompositionLocalProvider(
        LocalDivTrackColors provides extraColors,
        LocalBetaAppearance provides appearance,
        LocalDensity provides effectiveDensity,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DivTrackTypography,
            shapes = if (appearance.enabled) BetaShapes else DivTrackShapes,
            content = content,
        )
    }
}
