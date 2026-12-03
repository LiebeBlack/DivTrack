package com.liebeblack.divtrack.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.liebeblack.divtrack.R

/**
 * Widget detallado: oficial, paralelo y brecha en una sola tarjeta.
 *
 * Es el más completo de los tres y el único que necesita el paralelo, así que respeta lo que
 * el panel oculta: si el usuario apagó «tasa paralela» (o activó «ocultar tasa no oficial»),
 * `WidgetUpdater` guarda `null` y aquí se pinta «—» sin la píldora de la brecha, en lugar de
 * mostrar una cifra que la app ya no considera.
 *
 * La brecha se calcula sobre los dos valores guardados, con el mismo formateo que el panel
 * (`CurrencyFormatters.percent`), para que el widget y la pantalla de tasas no discrepen.
 */
class DetailRateWidgetProvider : BaseRateWidget() {

    override fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
    ) {
        val data = WidgetDataManager.getInstance(context).read()
        val views = RemoteViews(context.packageName, R.layout.widget_detail)

        views.setTextViewText(
            R.id.widget_detail_official_value,
            if (data.hasOfficial) {
                context.getString(R.string.widget_rate_format, WidgetFormatting.rate(data.officialRate))
            } else {
                context.getString(R.string.widget_no_data)
            },
        )

        val parallel = data.parallelRate?.takeIf { value -> value > 0.0 }
        views.setTextViewText(
            R.id.widget_detail_parallel_value,
            if (parallel != null) {
                context.getString(R.string.widget_rate_format, WidgetFormatting.rate(parallel))
            } else {
                context.getString(R.string.widget_no_data)
            },
        )

        val spread = if (data.hasOfficial) {
            WidgetFormatting.spread(official = data.officialRate, parallel = parallel)
        } else {
            null
        }
        views.setViewVisibility(
            R.id.widget_detail_spread,
            if (spread != null) View.VISIBLE else View.GONE,
        )
        if (spread != null) {
            views.setTextViewText(
                R.id.widget_detail_spread,
                context.getString(R.string.widget_detail_spread, spread),
            )
        }

        views.setTextViewText(
            R.id.widget_detail_checked,
            if (data.hasCheckedAt) {
                context.getString(R.string.widget_updated, WidgetFormatting.checkedAt(data.timestamp))
            } else {
                context.getString(R.string.widget_loading)
            },
        )

        views.setOnClickPendingIntent(
            R.id.widget_detail_container,
            WidgetUpdater.openAppPendingIntent(context),
        )
        views.setOnClickPendingIntent(
            R.id.widget_detail_refresh,
            WidgetUpdater.refreshPendingIntent(
                context,
                DetailRateWidgetProvider::class.java,
                widgetId,
            ),
        )

        appWidgetManager.updateAppWidget(widgetId, views)
    }
}
