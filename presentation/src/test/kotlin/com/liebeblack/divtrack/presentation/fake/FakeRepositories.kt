package com.liebeblack.divtrack.presentation.fake

import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.domain.model.AppearanceDensity
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.SyncSummary
import com.liebeblack.divtrack.domain.model.ThemeMode
import com.liebeblack.divtrack.domain.model.UserSettings
import com.liebeblack.divtrack.domain.repository.RateRepository
import com.liebeblack.divtrack.domain.repository.SettingsRepository
import com.liebeblack.divtrack.domain.scheduler.SyncScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Repositorio de tasas simulado. Permite guionizar la respuesta de la red sin tocar el
 * ViewModel: cada test decide si la sincronización responde, falla o responde a medias.
 */
class FakeRateRepository : RateRepository {

    val rates = MutableStateFlow<List<ExchangeRate>>(emptyList())

    var refreshResult: Result<SyncSummary> = Result.Success(
        SyncSummary(
            updatedSources = emptyList(),
            providerIds = emptyList(),
            failures = emptyList(),
            fetchedAtMillis = 0L,
        ),
    )
    var refreshCalls: Int = 0
        private set
    var testProvidersCalls: Int = 0
        private set
    var diagnostics: ProviderDiagnostics = ProviderDiagnostics(statuses = emptyList())

    /** La caché de este fake no se daña nunca; los tests que la «reconstruyan» lo simulan. */
    val cacheRebuild = MutableStateFlow(false)

    override fun observeRates(): Flow<List<ExchangeRate>> = rates

    override fun observeCacheRebuild(): Flow<Boolean> = cacheRebuild

    override suspend fun refreshRates(force: Boolean): Result<SyncSummary> {
        refreshCalls++
        return refreshResult
    }

    override suspend fun testProviders(): ProviderDiagnostics {
        testProvidersCalls++
        return diagnostics
    }

    override suspend fun getCurrentRate(source: RateSource): ExchangeRate? =
        rates.value.firstOrNull { it.source == source }

    override fun observeCurrentRate(source: RateSource): Flow<ExchangeRate?> =
        rates.map { list -> list.firstOrNull { it.source == source } }
}

/** Preferencias simuladas en memoria. */
class FakeSettingsRepository(
    initial: UserSettings = UserSettings(),
) : SettingsRepository {

    val settings = MutableStateFlow(initial)

    override fun observeSettings(): Flow<UserSettings> = settings

    override suspend fun setThemeMode(mode: ThemeMode) {
        settings.value = settings.value.copy(themeMode = mode)
    }

    override suspend fun setDefaultSource(source: RateSource) {
        settings.value = settings.value.copy(defaultSource = source)
    }

    override suspend fun setAutoSyncEnabled(enabled: Boolean) {
        settings.value = settings.value.copy(autoSyncEnabled = enabled)
    }

    override suspend fun setSyncInterval(minutes: Int) {
        settings.value = settings.value.copy(syncIntervalMinutes = minutes)
    }

    override suspend fun setDefaultProvider(providerId: String?) {
        settings.value = settings.value.copy(defaultProviderId = providerId)
    }

    override suspend fun setSyncOnWifiOnly(enabled: Boolean) {
        settings.value = settings.value.copy(syncOnWifiOnly = enabled)
    }

    override suspend fun setWelcomeCompleted(completed: Boolean) {
        settings.value = settings.value.copy(welcomeCompleted = completed)
    }

    override suspend fun setShowParallelRate(enabled: Boolean) {
        settings.value = settings.value.copy(showParallelRate = enabled)
    }

    override suspend fun setEnablePersistentNotification(enabled: Boolean) {
        settings.value = settings.value.copy(enablePersistentNotification = enabled)
    }

    override suspend fun setHideUnofficialRate(enabled: Boolean) {
        settings.value = settings.value.copy(hideUnofficialRate = enabled)
    }

    override suspend fun setCustomOfficialRate(rate: Double) {
        settings.value = settings.value.copy(customOfficialRate = rate)
    }

    override suspend fun setCustomParallelRate(rate: Double) {
        settings.value = settings.value.copy(customParallelRate = rate)
    }

    override suspend fun setBetaAppearanceEnabled(enabled: Boolean) {
        settings.value = settings.value.copy(betaAppearanceEnabled = enabled)
    }

    override suspend fun setAppearanceDensity(density: AppearanceDensity) {
        settings.value = settings.value.copy(appearanceDensity = density)
    }

    override suspend fun setAppearanceTextScalePercent(percent: Int) {
        settings.value = settings.value.copy(appearanceTextScalePercent = percent)
    }

    override suspend fun setAppearanceOledBlack(enabled: Boolean) {
        settings.value = settings.value.copy(appearanceOledBlack = enabled)
    }

    override suspend fun setAppearanceShowSecondaryDetails(enabled: Boolean) {
        settings.value = settings.value.copy(appearanceShowSecondaryDetails = enabled)
    }
}

/** Programador simulado: registra lo que WorkManager habría hecho. */
class FakeSyncScheduler : SyncScheduler {

    var scheduledIntervalMinutes: Int? = null
        private set
    var scheduledWifiOnly: Boolean? = null
        private set
    var cancelCalls: Int = 0
        private set

    override suspend fun schedulePeriodic(intervalMinutes: Int, wifiOnly: Boolean) {
        scheduledIntervalMinutes = intervalMinutes
        scheduledWifiOnly = wifiOnly
    }

    override suspend fun cancelPeriodic() {
        cancelCalls++
    }
}
