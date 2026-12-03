package com.liebeblack.divtrack.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/**
 * Ciclo de vida común de los widgets de DivTrack.
 *
 * Los tres (clásico, minimal y detallado) solo cambian el layout y lo que escriben en él; el
 * registro de la acción de refresco y la programación de WorkManager son idénticos. Tenerlos
 * una sola vez evita el fallo clásico de añadir un widget nuevo y olvidar programarle las
 * actualizaciones: se queda con la hora congelada para siempre.
 *
 * `AppWidgetProvider` no puede usar `@AndroidEntryPoint` (Android lo instancia directamente),
 * así que lo único inyectable aquí es la caché estática de `WidgetDataManager`.
 */
abstract class BaseRateWidget : AppWidgetProvider() {

    /** Pinta un widget concreto con lo que hay en la caché. */
    protected abstract fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
    )

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { widgetId -> render(context, appWidgetManager, widgetId) }

        // Un widget recién añadido pintaría «Sin datos» hasta que el trabajo periódico de tres
        // horas encontrara red. Si la caché está vacía, se pide una pasada ya; si tiene datos,
        // no se toca la red (el repintado es gratis).
        if (!WidgetDataManager.getInstance(context).read().hasCheckedAt) {
            RateWidgetWorker.enqueueUpdate(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Toque en «Actualizar»: una pasada de red real, no un repintado de la caché.
        if (intent.action == WidgetContract.ACTION_REFRESH) {
            RateWidgetWorker.enqueueUpdate(context)
        }
    }

    override fun onEnabled(context: Context) {
        RateWidgetWorker.schedulePeriodicUpdates(context)
    }

    override fun onDisabled(context: Context) {
        // Solo se cancela cuando ya no queda NINGÚN widget de ningún tipo: antes, quitar el
        // clásico apagaba el trabajo periódico del minimal y del detallado, que se quedaban
        // con la hora congelada hasta que se volviera a añadir un clásico.
        if (!WidgetUpdater.hasAnyWidget(context)) {
            RateWidgetWorker.cancelPeriodicUpdates(context)
        }
    }
}
