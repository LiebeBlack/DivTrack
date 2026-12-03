package com.liebeblack.divtrack.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.liebeblack.divtrack.MainActivity
import com.liebeblack.divtrack.R
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.repository.RateRepository
import com.liebeblack.divtrack.domain.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Servicio en primer plano que mantiene una notificación con las tasas vigentes.
 *
 * Decisiones que no son obvias:
 *
 * 1. **Nada de texto fijo en el código.** Los importes y las dos líneas de la notificación
 *    salen de recursos (es-VE e inglés), igual que el resto de la app.
 * 2. **El formato es el de la app**, no el del dispositivo: `CurrencyFormatters` fija la
 *    convención venezolana (1.234,56). Un `DecimalFormat("#,##0.00")` con el locale del
 *    teléfono mostraba 866.56 en un móvil configurado en inglés, distinto del panel.
 * 3. **Tipo de servicio según la API.** Desde Android 15 (API 35) un servicio `dataSync` tiene
 *    un techo de seis horas cada 24, así que una notificación pensada para quedarse acabaría
 *    muriendo sola. En API 34+ se declara `specialUse` (información en pantalla, sin
 *    transferencia de datos); en versiones anteriores se conserva `dataSync`, que es el único
 *    tipo disponible para esta función. El manifiesto declara ambos.
 * 4. **Solo se repinta cuando cambia el texto.** El flujo de Room puede emitir el mismo valor
 *    varias veces (por ejemplo, al cambiar una preferencia); notificar de nuevo sin cambios
 *    gasta batería y puede hacer parpadear la notificación.
 */
@AndroidEntryPoint
class RateNotificationService : Service() {

    @Inject
    lateinit var rateRepository: RateRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    /** Último texto publicado, para no repetir `notify` sin cambios reales. */
    private var lastNotificationText: String? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        observeRates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val loading = getString(R.string.notification_loading)
        // El sistema exige `startForeground` en los primeros segundos; se publica ya un texto
        // honesto ("Obteniendo tasas…") y el flujo lo sustituye en cuanto Room emite.
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(contentText = loading, expandedText = loading),
            foregroundServiceType(),
        )
        return START_STICKY
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun foregroundServiceType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun createContentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun observeRates() {
        combine(
            // Un solo flujo de Room en lugar de dos observadores (uno por fuente): la lista ya
            // trae ambas tasas con las manuales aplicadas, así que el servicio abre una
            // consulta y una preferencia en vez de dos de cada.
            rateRepository.observeRates(),
            settingsRepository.observeSettings(),
        ) { rates, settings -> rates to settings }
            .onEach { (rates, settings) ->
                if (!settings.enablePersistentNotification) {
                    stopSelf()
                    return@onEach
                }
                val official = rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }
                val parallel = rates.firstOrNull { rate -> rate.source == RateSource.PARALELO }
                updateNotification(
                    officialText = formatRate(official?.value),
                    parallelText = formatRate(parallel?.value),
                    // Las dos preferencias significan lo mismo de cara a la notificación: si el
                    // panel no pinta el paralelo (`showParallelRate` apagado o «ocultar tasa no
                    // oficial» activo), la notificación tampoco puede enseñarlo. Antes solo se
                    // miraba la segunda, así que el paralelo desaparecía del panel y seguía
                    // vivo en la notificación.
                    hideUnofficial = settings.hideUnofficialRate || !settings.showParallelRate,
                )
            }
            .launchIn(serviceScope)
    }

    private fun formatRate(value: Double?): String =
        value?.let { rate -> CurrencyFormatters.amount(rate) }
            ?: getString(R.string.notification_value_missing)

    @SuppressLint("MissingPermission")
    private fun updateNotification(officialText: String, parallelText: String, hideUnofficial: Boolean) {
        val contentText = if (hideUnofficial) {
            getString(R.string.notification_text_official, officialText)
        } else {
            getString(R.string.notification_text_both, officialText, parallelText)
        }
        if (contentText == lastNotificationText) return

        lastNotificationText = contentText
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(contentText = contentText, expandedText = contentText),
        )
    }

    private fun buildNotification(contentText: String, expandedText: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(createContentIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .build()

    companion object {
        private const val CHANNEL_ID = "rate_notification_channel"
        private const val NOTIFICATION_ID = 1001

        fun startService(context: Context) {
            val intent = Intent(context, RateNotificationService::class.java)
            context.startForegroundService(intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, RateNotificationService::class.java)
            context.stopService(intent)
        }
    }
}
