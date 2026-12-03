package com.liebeblack.divtrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.liebeblack.divtrack.MainActivity
import com.liebeblack.divtrack.domain.model.ExchangeRate

/**
 * Punto único por el que se actualizan los widgets.
 *
 * Vuelca la tasa **ya guardada** a `SharedPreferences` y repinta los tres proveedores
 * registrados. Existe porque antes el worker guardaba y avisaba por su cuenta, y cualquier
 * otra ruta que dejara la tasa en Room (un refresco del panel o la comprobación de fuentes de
 * Ajustes) dejaba el widget con la hora vieja hasta el siguiente trabajo de tres horas.
 */
internal object WidgetUpdater {

    /** Proveedores que se repintan juntos. Añadir un widget nuevo es añadirlo a esta lista. */
    private val providers: List<Class<out BaseRateWidget>> = listOf(
        RateWidgetProvider::class.java,
        MinimalRateWidgetProvider::class.java,
        DetailRateWidgetProvider::class.java,
    )

    /**
     * Guarda el estado y repinta, si hay algún widget colocado.
     *
     * @param parallel `null` cuando el panel oculta el paralelo (preferencia del usuario) o no
     * hay dato: el widget detallado borra esa columna en vez de dejar la última cifra.
     */
    fun publish(context: Context, official: ExchangeRate, parallel: ExchangeRate?) {
        val written = WidgetDataManager.getInstance(context).save(
            officialRate = official.value,
            parallelRate = parallel?.value,
            // Hora de la COMPROBACIÓN, no la de publicación del proveedor: el oficial llega
            // fechado a medianoche, así que el widget mostraba "Comprobado: 00:00" aunque la
            // comprobación fuera de las 21:01.
            timestamp = official.fetchedAtMillis,
            source = official.providerId,
        )
        // Sin escritura no hay nada nuevo que pintar: Room emitió lo mismo que ya estaba.
        if (written) refreshAll(context)
    }

    /** Repinta los widgets colocados, sin tocar la caché. */
    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        providers.forEach { provider ->
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isEmpty()) return@forEach

            context.sendBroadcast(
                Intent(context, provider).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                },
            )
        }
    }

    /** `true` si hay al menos un widget de cualquier tipo en la pantalla de inicio. */
    fun hasAnyWidget(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return providers.any { provider ->
            manager.getAppWidgetIds(ComponentName(context, provider)).isNotEmpty()
        }
    }

    /** Abre la app; el `PendingIntent` es idéntico para todos los widgets, así que se reutiliza. */
    fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Botón «Actualizar» de un widget concreto.
     *
     * El `requestCode` es el id del widget: dos widgets distintos necesitan `PendingIntent`
     * distintos, o el segundo heredaría el del primero.
     */
    fun refreshPendingIntent(
        context: Context,
        provider: Class<out BaseRateWidget>,
        widgetId: Int,
    ): PendingIntent {
        val intent = Intent(context, provider).apply {
            action = WidgetContract.ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            widgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private const val REQUEST_CODE_OPEN_APP = 0
}
