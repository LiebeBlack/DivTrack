package com.liebeblack.divtrack.widget

import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formato único para todo lo que se pinta fuera de Compose (widgets).
 *
 * Antes vivía dentro de `RateWidgetProvider`; con tres widgets, la alternativa era copiarlo
 * tres veces y acabar con una cifra formateada de una manera en el widget clásico y de otra en
 * el detallado. Aquí se usa el mismo `CurrencyFormatters` que el panel, así que la coma
 * decimal y la zona horaria son las de la app aunque el teléfono esté en inglés.
 *
 * Los `DateTimeFormatter` son inmutables y thread-safe: se construyen una sola vez.
 */
internal object WidgetFormatting {

    private val locale: Locale = Locale.forLanguageTag(AppConstants.LOCALE_TAG)
    private val zone: ZoneId = ZoneId.of(AppConstants.TIME_ZONE_ID)

    private val timeFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", locale).withZone(zone)

    private val dateTimeFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM · HH:mm", locale).withZone(zone)

    /** "859,06" (sin unidad: cada layout pone la suya con `widget_rate_format`). */
    fun rate(value: Double): String = CurrencyFormatters.amount(value)

    /**
     * Cuándo se comprobó la tasa: solo la hora si es de hoy; día y hora si no.
     *
     * Un widget que dice «Comprobado 09:00» para un dato de anteayer es peor que no poner
     * nada, y `SharedPreferences` sobrevive a que la app esté días cerrada.
     */
    fun checkedAt(millis: Long): String {
        val instant = Instant.ofEpochMilli(millis)
        return if (instant.atZone(zone).toLocalDate() == LocalDate.now(zone)) {
            timeFormat.format(instant)
        } else {
            dateTimeFormat.format(instant)
        }
    }

    /**
     * Brecha entre el paralelo y el oficial, en porcentaje, o `null` si no hay dos valores
     * utilizables.
     *
     * Se calcula sobre el oficial guardado (no sobre el publicado por el proveedor) porque es
     * lo que el usuario compara en el panel: la brecha es «cuánto más caro está el paralelo»,
     * sin depender de qué API trajo cada cifra.
     */
    fun spread(official: Double, parallel: Double?): String? {
        if (parallel == null || official <= 0.0 || parallel <= 0.0) return null
        val percent = (parallel - official) / official * PERCENT_FACTOR
        if (!percent.isFinite()) return null
        return CurrencyFormatters.percent(percent)
    }

    private const val PERCENT_FACTOR = 100.0
}
