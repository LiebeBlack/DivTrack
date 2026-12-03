package com.liebeblack.divtrack

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.UserSettings
import com.liebeblack.divtrack.domain.repository.RateRepository
import com.liebeblack.divtrack.domain.repository.SettingsRepository
import com.liebeblack.divtrack.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Application de DivTrack.
 *
 * Implementa [Configuration.Provider] para que WorkManager use la fábrica de Hilt: así el
 * `RateSyncWorker` recibe sus dependencias por inyección en lugar de construirlas a mano
 * (que es de donde salen los `ServiceLocator` y los acoplamientos que Clean Architecture
 * intenta evitar).
 *
 * Además mantiene los **widgets al día con Room**: cualquier escritura de las tasas (refresco
 * del panel, trabajo periódico o la comprobación de fuentes de Ajustes) se vuelca a la caché
 * del widget en el acto. Antes solo lo hacía el trabajo periódico de tres horas, así que
 * comprobar fuentes actualizaba la app y dejaba el widget con la hora anterior.
 */
@HiltAndroidApp
class DivTrackApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var rateRepository: RateRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    /** Scope de proceso: la observación vive lo que viva la app (una sola consulta a Room). */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.ERROR)
            .build()

    override fun onCreate() {
        super.onCreate()
        observeRatesForWidget()
    }

    /**
     * Room es la fuente de verdad también para los widgets: `RemoteViews` se dibuja fuera de un
     * scope de corrutinas, así que el flujo deja el dato en `SharedPreferences` y avisa a los
     * proveedores. Las preferencias entran en el `combine` porque apagar el paralelo tiene que
     * borrarlo también del widget detallado, no solo del panel.
     *
     * Un fallo aquí no puede tumbar el arranque: se registra y la app sigue (el widget se
     * quedará con el último dato bueno, que es la degradación honesta).
     */
    private fun observeRatesForWidget() {
        combine(
            rateRepository.observeRates(),
            settingsRepository.observeSettings(),
        ) { rates, settings -> rates to settings }
            .onEach { (rates, settings) ->
                val official = rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }
                    ?: return@onEach
                WidgetUpdater.publish(
                    context = this,
                    official = official,
                    parallel = parallelForWidget(rates, settings),
                )
            }
            // `catch` y no `runCatching` alrededor de `launchIn`: esto último devuelve el `Job`
            // enseguida y no vería el fallo de un flujo que muere después.
            .catch { throwable ->
                Log.w(TAG, "No se pudo mantener el widget al día con Room", throwable)
            }
            .launchIn(appScope)
    }

    /**
     * El paralelo que puede ver el widget, o `null` si el usuario lo oculta (misma regla que
     * la notificación persistente: `showParallelRate` y `hideUnofficialRate` significan lo
     * mismo de cara a una superficie que no tiene ajustes propios).
     */
    private fun parallelForWidget(rates: List<ExchangeRate>, settings: UserSettings): ExchangeRate? {
        if (!settings.showParallelRate || settings.hideUnofficialRate) return null
        return rates.firstOrNull { rate -> rate.source == RateSource.PARALELO }
    }

    private companion object {
        const val TAG = "DivTrackApplication"
    }
}
