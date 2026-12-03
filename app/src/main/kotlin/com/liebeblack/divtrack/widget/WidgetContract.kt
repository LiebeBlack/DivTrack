package com.liebeblack.divtrack.widget

/**
 * Piezas que comparten los tres widgets de la app.
 *
 * Los tres leen la misma caché (`WidgetDataManager`) y se repintan a la vez: si cada uno
 * tuviera su propia acción o su propio formato, la misma tasa podría aparecer con dos horas
 * distintas en dos widgets colocados en la misma pantalla de inicio.
 */
internal object WidgetContract {

    /**
     * Acción del botón «Actualizar» del widget.
     *
     * Es explícita (no la de `AppWidgetManager`) porque el toque debe lanzar una pasada de red
     * inmediata, no un repintado con los datos cacheados.
     */
    const val ACTION_REFRESH: String = "com.liebeblack.divtrack.widget.REFRESH"
}
