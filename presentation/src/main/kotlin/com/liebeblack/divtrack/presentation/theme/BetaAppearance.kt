package com.liebeblack.divtrack.presentation.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liebeblack.divtrack.domain.model.AppearanceDensity

/**
 * Preferencias de la interfaz beta, ya resueltas para la capa Compose.
 *
 * Se pasa por `CompositionLocal` para que cualquier pantalla (panel, calculadora, ajustes,
 * bienvenida) pueda adaptarse sin arrastrar parámetros por toda la jerarquía. Es un objeto
 * inmutable y estable, así que leerlo no invalida composiciones que no lo usan.
 */
@Immutable
data class BetaAppearance(
    val enabled: Boolean = false,
    val density: AppearanceDensity = AppearanceDensity.COMFORTABLE,
    val textScalePercent: Int = 100,
    val oledBlack: Boolean = false,
    val showSecondaryDetails: Boolean = true,
) {
    /** Escala adicional sobre la del sistema, acotada a los valores que ofrece Ajustes. */
    val textScale: Float get() = textScalePercent.coerceIn(100, 130) / 100f

    val sectionGap: Dp get() = if (density == AppearanceDensity.COMPACT) 12.dp else 20.dp

    val cardPadding: Dp get() = if (density == AppearanceDensity.COMPACT) 16.dp else 24.dp

    companion object {
        val Disabled: BetaAppearance = BetaAppearance()
    }
}

val LocalBetaAppearance = staticCompositionLocalOf { BetaAppearance.Disabled }