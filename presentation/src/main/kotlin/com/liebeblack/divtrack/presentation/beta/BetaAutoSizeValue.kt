package com.liebeblack.divtrack.presentation.beta

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Cifra que se adapta al ancho disponible antes de recortarse.
 *
 * El problema real: una tasa como `1.234.567,89 Bs.` a 30 sp con la escala de texto al 130 %
 * no cabe en un móvil de 320 dp. Fijar un tamaño menor empeora la lectura en pantallas
 * grandes; dejarlo fijo y confiar en `Ellipsis` corta la cifra, que es justo lo que no puede
 * pasar en una app de tasas.
 *
 * La solución es el auto-size de Compose ([TextAutoSize.StepBased]): mide la cifra real y baja
 * el tamaño en pasos de 0,5 sp hasta [minSp]. Antes se estimaba el ancho con una heurística
 * (caracteres × 0,52), que fallaba con cifras estrechas o con separadores de miles; medir el
 * texto de verdad elimina esa clase de error y el `BoxWithConstraints` que la sostenía.
 */
@Composable
internal fun BetaAutoSizeValue(
    text: String,
    color: Color,
    style: TextStyle,
    maxSp: Float,
    minSp: Float,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        // `lineHeight` sin fijar deja que el interlineado siga al tamaño que resuelve el
        // auto-size; el del estilo base está pensado para otro tamaño y abre un hueco de más.
        style = style.copy(lineHeight = TextUnit.Unspecified),
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            minFontSize = minSp.sp,
            maxFontSize = maxSp.sp,
            stepSize = 0.5.sp,
        ),
    )
}
