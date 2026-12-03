package com.liebeblack.divtrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.liebeblack.divtrack.MainActivity
import com.liebeblack.divtrack.R
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * AppWidgetProvider ultra-optimizado para mostrar la tasa del dólar oficial.
 *
 * Principios de optimización:
 * - Cero consumo en segundo plano: solo se activa por WorkManager o acción del usuario
 * - Datos persistidos en SharedPreferences para renderizado instantáneo sin bloqueos
 * - Layout simple sin jerarquías anidadas complejas
 * - Libera memoria inmediatamente después de renderizar
 *
 * NOTA: AppWidgetProviders no pueden usar @AndroidEntryPoint porque Android
 * crea instancias directamente. Se usa una instancia estática de WidgetDataManager.
 */
class RateWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Actualizar cada widget individualmente con datos cacheados
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        when (intent.action) {
            ACTION_REFRESH -> {
                // Actualización manual: disparar WorkManager
                RateWidgetWorker.enqueueUpdate(context)
            }
        }
    }

    override fun onEnabled(context: Context) {
        // Widget añadido: programar actualización periódica
        RateWidgetWorker.schedulePeriodicUpdates(context)
    }

    override fun onDisabled(context: Context) {
        // Widget eliminado: cancelar trabajo periódico
        RateWidgetWorker.cancelPeriodicUpdates(context)
    }

    private fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
    ) {
        // Obtener datos cacheados (instantáneo, sin bloqueos)
        val data = WidgetDataManager.getInstance(context).getCachedRate()

        val views = RemoteViews(context.packageName, R.layout.rate_widget)

        // Monto
        views.setTextViewText(
            R.id.widget_rate,
            if (data.rate > 0) {
                "${formatRate(data.rate)} Bs/USD"
            } else {
                context.getString(R.string.widget_no_data)
            },
        )

        // Hora de actualización
        views.setTextViewText(
            R.id.widget_updated,
            if (data.timestamp > 0) {
                context.getString(
                    R.string.widget_updated,
                    formatTime(Instant.ofEpochMilli(data.timestamp)),
                )
            } else {
                context.getString(R.string.widget_loading)
            },
        )

        // Tocar el widget abre la app
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_container, openAppPendingIntent)

        // Botón de actualización manual
        val refreshIntent = Intent(context, RateWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        val refreshPendingIntent = PendingIntent.getBroadcast(
            context,
            widgetId,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_refresh, refreshPendingIntent)

        // Actualizar widget
        appWidgetManager.updateAppWidget(widgetId, views)
    }

    companion object {
        private const val ACTION_REFRESH = "com.liebeblack.divtrack.widget.REFRESH"

        /**
         * Mismo formato que el resto de la app (es-VE: 1.234,56). Antes el widget usaba el
         * locale del teléfono, así que un dispositivo en inglés mostraba 866.56 mientras la
         * pantalla mostraba 866,56 para la misma tasa.
         */
        private fun formatRate(value: Double): String = CurrencyFormatters.amount(value)

        /**
         * `DateTimeFormatter` es inmutable y thread-safe. La zona es la de la app
         * (America/Caracas), no la del dispositivo, para que la hora coincida con la del panel.
         */
        private val timeFormat: DateTimeFormatter = DateTimeFormatter
            .ofPattern("HH:mm", Locale.forLanguageTag(AppConstants.LOCALE_TAG))
            .withZone(ZoneId.of(AppConstants.TIME_ZONE_ID))

        /** Misma zona y convención que el panel, con la fecha cuando no es de hoy. */
        private val appZone: ZoneId = ZoneId.of(AppConstants.TIME_ZONE_ID)

        private val dateTimeFormat: DateTimeFormatter = DateTimeFormatter
            .ofPattern("d MMM · HH:mm", Locale.forLanguageTag(AppConstants.LOCALE_TAG))
            .withZone(appZone)

        /**
         * Solo la hora si la comprobación es de hoy; si no, día y hora. Un widget que dice
         * "Actualizado 09:00" para un dato de anteayer es peor que no poner nada.
         */
        private fun formatTime(instant: Instant): String =
            if (instant.atZone(appZone).toLocalDate() == LocalDate.now(appZone)) {
                timeFormat.format(instant)
            } else {
                dateTimeFormat.format(instant)
            }

        /**
         * Actualiza todos los widgets activos (llamado cuando cambia la tasa global).
         */
        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val widgetIds = appWidgetManager.getAppWidgetIds(
                ComponentName(context, RateWidgetProvider::class.java),
            )
            if (widgetIds.isNotEmpty()) {
                val intent = Intent(context, RateWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, widgetIds)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
