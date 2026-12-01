package com.liebeblack.divtrack.lite

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application de DivTrack Lite.
 *
 * Implementa [Configuration.Provider] para que WorkManager use [HiltWorkerFactory] y pueda
 * ejecutar `RateSyncWorker` en segundo plano con las mismas dependencias inyectadas que la
 * app completa (Room, red y repositorio).
 */
@HiltAndroidApp
class LiteApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.ERROR)
            .build()
}
