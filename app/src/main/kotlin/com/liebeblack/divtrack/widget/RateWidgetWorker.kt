package com.liebeblack.divtrack.widget

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.liebeblack.divtrack.core.common.result.Result as DomainResult
import com.liebeblack.divtrack.data.worker.isWorthRetrying
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.repository.RateRepository
import com.liebeblack.divtrack.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Worker de WorkManager que mantiene frescos los tres widgets cada 3 horas.
 *
 * Optimizaciones:
 * - Restricciones: solo ejecuta con internet y batería suficiente
 * - Una sola pasada de red para los tres widgets (la caché es compartida)
 * - Sin Foreground Services ni AlarmManager
 * - Single execution por periodo para evitar duplicados
 */
@HiltWorker
class RateWidgetWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val rateRepository: RateRepository,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            // Ejecutar en dispatcher IO para no bloquear
            withContext(Dispatchers.IO) {
                // Intentar refrescar desde la red; si no hay conexión, se usará la tasa en Room
                val refresh = rateRepository.refreshRates()

                // Una lectura de ambas tasas (con las manuales aplicadas) en lugar de dos
                // consultas por fuente: el widget detallado necesita el paralelo y el clásico
                // no, pero comparten la misma caché.
                val rates = rateRepository.observeRates().first()
                val official = rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }

                if (official != null) {
                    val settings = settingsRepository.observeSettings().first()
                    // Mismo criterio que la notificación y el panel: si el usuario oculta el
                    // paralelo, el widget detallado no debe seguir enseñándolo.
                    val parallel = if (settings.showParallelRate && !settings.hideUnofficialRate) {
                        rates.firstOrNull { rate -> rate.source == RateSource.PARALELO }
                    } else {
                        null
                    }

                    WidgetUpdater.publish(context, official = official, parallel = parallel)

                    Result.success()
                } else {
                    // Sin datos guardados: solo se reintenta lo que puede cambiar por esperar
                    // (red, timeout, 5xx), la misma regla que el worker de tasas (ADR 22). Un
                    // 404 o una respuesta ilegible dan el mismo resultado 30 s después.
                    val error = (refresh as? DomainResult.Error)?.error
                    if (error != null && error.isWorthRetrying()) Result.retry() else Result.failure()
                }
            }
        } catch (e: CancellationException) {
            // Cancelación externa: no reintentar
            throw e
        } catch (e: Exception) {
            // Error inesperado: reintentar con backoff
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "rate_widget_update"
        private const val MANUAL_WORK_NAME = "rate_widget_manual_update"

        /**
         * Restricciones inteligentes para optimizar batería:
         * - Solo con internet activo
         * - No en batería ultra baja
         * - Evita ejecución cuando el dispositivo está ahorrando energía
         */
        private val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        /**
         * Programa actualización periódica cada 3 horas.
         * WorkManager mínimo: 15 minutos, pero usamos 3 horas como solicitado.
         */
        fun schedulePeriodicUpdates(context: Context) {
            val periodicRequest = PeriodicWorkRequestBuilder<RateWidgetWorker>(
                repeatInterval = 3,
                repeatIntervalTimeUnit = TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP, // No reemplazar si ya existe
                periodicRequest,
            )
        }

        /**
         * Cancela actualización periódica (cuando se elimina el último widget).
         */
        fun cancelPeriodicUpdates(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        /**
         * Dispara una actualización inmediata (botón de cualquier widget).
         *
         * Un solo nombre y `REPLACE`: WorkManager trata el nombre único como global, así que un
         * trabajo de una sola vez que reutilizara [WORK_NAME] quedaría descartado en silencio
         * (`KEEP`) mientras la programación periódica exista.
         */
        fun enqueueUpdate(context: Context) {
            val oneTimeRequest = OneTimeWorkRequestBuilder<RateWidgetWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                MANUAL_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                oneTimeRequest,
            )
        }
    }
}
