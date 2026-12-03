package com.liebeblack.divtrack.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import com.liebeblack.divtrack.R

/**
 * Widget minimal: la cifra y la hora, nada más.
 *
 * Pensado para quien ya sabe qué es esa tasa y no quiere títulos, botones ni bordes: fondo
 * semitransparente, tipografía grande y una sola línea de contexto. Ocupa 2x2 y se puede
 * reducir a 1x1 sin recortar el número (el `autoSizeTextType` del layout baja hasta 16 sp).
 *
 * Sin botón propio a propósito: actualizar es abrir la app o tocar el widget, que ya abre la
 * app y deja la comprobación en marcha al volver (ventana de frescura del panel).
 */
class MinimalRateWidgetProvider : BaseRateWidget() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
    ) {
        val data = WidgetDataManager.getInstance(context).read()
        val views = RemoteViews(context.packageName, R.layout.widget_minimal)

        views.setTextViewText(
            R.id.widget_minimal_rate,
            if (data.hasOfficial) {
                context.getString(R.string.widget_rate_format, WidgetFormatting.rate(data.officialRate))
            } else {
                context.getString(R.string.widget_no_data)
            },
        )

        views.setTextViewText(
            R.id.widget_minimal_checked,
            if (data.hasCheckedAt) {
                WidgetFormatting.checkedAt(data.timestamp)
            } else {
                context.getString(R.string.widget_loading)
            },
        )

        views.setOnClickPendingIntent(
            R.id.widget_minimal_container,
            WidgetUpdater.openAppPendingIntent(context),
        )

        appWidgetManager.updateAppWidget(widgetId, views)
    }
}
