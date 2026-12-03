package com.liebeblack.divtrack.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import com.liebeblack.divtrack.R

/**
 * Widget clásico: la tasa oficial con su hora de comprobación y un botón de actualización.
 *
 * Es el que más información da sin llegar a ocupar media pantalla; sus hermanos
 * [MinimalRateWidgetProvider] y [DetailRateWidgetProvider] cubren los dos extremos (solo la
 * cifra / oficial + paralelo + brecha).
 *
 * El presupuesto vertical lo fija el layout (`rate_widget.xml`): ~104 dp para un 4x2, con la
 * fecha y el botón compartiendo fila para que entren completos incluso con la fuente al 130 %.
 */
class RateWidgetProvider : BaseRateWidget() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
    ) {
        val data = WidgetDataManager.getInstance(context).read()
        val views = RemoteViews(context.packageName, R.layout.rate_widget)

        views.setTextViewText(
            R.id.widget_rate,
            if (data.hasOfficial) {
                context.getString(R.string.widget_rate_format, WidgetFormatting.rate(data.officialRate))
            } else {
                context.getString(R.string.widget_no_data)
            },
        )

        views.setTextViewText(
            R.id.widget_updated,
            if (data.hasCheckedAt) {
                context.getString(R.string.widget_updated, WidgetFormatting.checkedAt(data.timestamp))
            } else {
                context.getString(R.string.widget_loading)
            },
        )

        // Tocar la tarjeta abre la app; el botón, en cambio, pide una pasada de red.
        views.setOnClickPendingIntent(
            R.id.widget_container,
            WidgetUpdater.openAppPendingIntent(context),
        )
        views.setOnClickPendingIntent(
            R.id.widget_refresh,
            WidgetUpdater.refreshPendingIntent(context, RateWidgetProvider::class.java, widgetId),
        )

        appWidgetManager.updateAppWidget(widgetId, views)
    }
}
