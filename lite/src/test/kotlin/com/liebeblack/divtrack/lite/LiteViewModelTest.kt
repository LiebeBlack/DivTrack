package com.liebeblack.divtrack.lite

import com.liebeblack.divtrack.core.common.error.DataError
import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.core.common.time.TimeProvider
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.domain.model.AppearanceDensity
import com.liebeblack.divtrack.domain.model.ConversionDirection
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.SyncSummary
import com.liebeblack.divtrack.domain.model.ThemeMode
import com.liebeblack.divtrack.domain.model.UserSettings
import com.liebeblack.divtrack.domain.repository.RateRepository
import com.liebeblack.divtrack.domain.repository.SettingsRepository
import com.liebeblack.divtrack.domain.scheduler.SyncScheduler
import com.liebeblack.divtrack.domain.usecase.CalculateConversionUseCase
import com.liebeblack.divtrack.domain.usecase.EnsureSyncScheduledUseCase
import com.liebeblack.divtrack.domain.usecase.ObserveRatesUseCase
import com.liebeblack.divtrack.domain.usecase.SyncRatesUseCase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class LiteViewModelTest {

    @get:Rule
    val mainDispatcherRule = LiteMainDispatcherRule()

    private lateinit var rateRepository: FakeLiteRateRepository
    private lateinit var settingsRepository: FakeLiteSettingsRepository
    private lateinit var syncScheduler: FakeLiteSyncScheduler
    private lateinit var timeProvider: FakeLiteTimeProvider

    @Before
    fun setUp() {
        rateRepository = FakeLiteRateRepository()
        settingsRepository = FakeLiteSettingsRepository()
        syncScheduler = FakeLiteSyncScheduler()
        timeProvider = FakeLiteTimeProvider()
        rateRepository.rates.value = listOf(
            ExchangeRate(
                source = RateSource.OFICIAL,
                value = 50.0,
                previousClose = 49.5,
                providerId = "DolarAPI",
                updatedAtMillis = 1_800_000_000_000L,
                fetchedAtMillis = 1_800_000_000_000L,
            ),
        )
    }

    @Test
    fun `al iniciar programa la sincronizacion periodica en segundo plano`() = runTest {
        val viewModel = createViewModel()
        collectState(viewModel)

        assertEquals(AppConstants.SYNC_DEFAULT_INTERVAL_MINUTES, syncScheduler.scheduledIntervalMinutes)
        assertEquals(false, syncScheduler.scheduledWifiOnly)
    }

    @Test
    fun `sin conexion muestra la ultima tasa guardada y permite calcular`() = runTest {
        rateRepository.refreshResult = Result.Error(DataError.Network())
        val viewModel = createViewModel()
        collectState(viewModel)

        viewModel.onAmountChanged("10")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.hasRate)
        assertTrue(state.isOffline)
        assertEquals(LiteSyncError.OFFLINE, state.syncErrorType)
        assertEquals("50,00 Bs.", state.valueText)
        assertEquals("500,00 Bs.", state.totalBsText)
        assertEquals("10,00", state.totalUsdText)
        assertTrue(state.canCopy)
    }

    @Test
    fun `sin tasa guardada y con fallo de red muestra estado sin datos`() = runTest {
        rateRepository.rates.value = emptyList()
        rateRepository.refreshResult = Result.Error(DataError.Network())
        val viewModel = createViewModel()
        collectState(viewModel)

        val state = viewModel.state.value
        assertFalse(state.hasRate)
        assertFalse(state.isLoading)
        assertEquals("—", state.valueText)
        assertFalse(state.canCopy)
    }

    @Test
    fun `calculadora convierte en ambos sentidos y sanea separadores duplicados`() = runTest {
        val viewModel = createViewModel()
        collectState(viewModel)

        viewModel.onAmountChanged("12,5,")
        advanceUntilIdle()
        assertEquals("12,5", viewModel.state.value.inputText)
        assertEquals("625,00 Bs.", viewModel.state.value.totalBsText)

        viewModel.swapDirection()
        viewModel.onAmountChanged("250")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isUsdToBs)
        assertEquals("5,00", viewModel.state.value.totalUsdText)
        assertEquals("250,00 Bs.", viewModel.state.value.totalBsText)

        viewModel.clearAmount()
        advanceUntilIdle()
        assertEquals("", viewModel.state.value.inputText)
        assertEquals("—", viewModel.state.value.totalUsdText)
        assertFalse(viewModel.state.value.canCopy)
    }

    @Test
    fun `copiar desglose emite el efecto con los valores calculados`() = runTest {
        val viewModel = createViewModel()
        collectState(viewModel)

        viewModel.onAmountChanged("4")
        advanceUntilIdle()

        var emitted: LiteEffect? = null
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            emitted = viewModel.effects.first()
        }

        viewModel.copyBreakdown()
        advanceUntilIdle()

        val copyEffect = emitted as? LiteEffect.CopyToClipboard
        assertNotNull(copyEffect)
        assertEquals(ConversionDirection.USD_TO_BS, copyEffect?.summary?.direction)
        assertEquals("4", copyEffect?.summary?.amountText)
        assertEquals("200,00 Bs.", copyEffect?.summary?.totalBsText)
        assertEquals("4,00", copyEffect?.summary?.totalUsdText)
        job.cancel()
    }

    @Test
    fun `onResumed no gasta red si acaba de sincronizar y reintenta si vencio la ventana`() = runTest {
        val viewModel = createViewModel()
        collectState(viewModel)
        assertEquals(1, rateRepository.refreshCalls)

        viewModel.onResumed()
        advanceUntilIdle()
        assertEquals(1, rateRepository.refreshCalls)

        timeProvider.nowMillis += AppConstants.RATE_RESUME_REFRESH_AFTER_MILLIS
        viewModel.onResumed()
        advanceUntilIdle()
        assertEquals(2, rateRepository.refreshCalls)
    }

    @Test
    fun `error no de red marca OTHER en lugar de OFFLINE`() = runTest {
        rateRepository.refreshResult = Result.Error(DataError.Timeout())
        val viewModel = createViewModel()
        collectState(viewModel)

        val state = viewModel.state.value
        assertEquals(LiteSyncError.OTHER, state.syncErrorType)
        assertFalse(state.isOffline)
        assertNull(state.syncErrorType?.takeIf { it == LiteSyncError.OFFLINE })
    }

    private fun createViewModel(): LiteViewModel = LiteViewModel(
        observeRates = ObserveRatesUseCase(rateRepository),
        syncRates = SyncRatesUseCase(rateRepository),
        ensureSyncScheduled = EnsureSyncScheduledUseCase(settingsRepository, syncScheduler),
        calculateConversion = CalculateConversionUseCase(),
        timeProvider = timeProvider,
    )

    private fun TestScope.collectState(viewModel: LiteViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect { }
        }
        advanceUntilIdle()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LiteMainDispatcherRule : TestWatcher() {
    private val dispatcher = StandardTestDispatcher()

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

private class FakeLiteRateRepository : RateRepository {
    val rates = MutableStateFlow<List<ExchangeRate>>(emptyList())
    var refreshResult: Result<SyncSummary> = Result.Success(
        SyncSummary(
            updatedSources = listOf(RateSource.OFICIAL),
            providerIds = listOf("DolarAPI"),
            failures = emptyList(),
            fetchedAtMillis = 1_800_000_000_000L,
        ),
    )
    var refreshCalls: Int = 0
        private set

    override fun observeRates(): Flow<List<ExchangeRate>> = rates
    override fun observeCacheRebuild(): Flow<Boolean> = MutableStateFlow(false)
    override suspend fun refreshRates(force: Boolean): Result<SyncSummary> {
        refreshCalls++
        return refreshResult
    }

    override suspend fun testProviders(): ProviderDiagnostics = ProviderDiagnostics(emptyList())
    override suspend fun getCurrentRate(source: RateSource): ExchangeRate? =
        rates.value.firstOrNull { it.source == source }

    override fun observeCurrentRate(source: RateSource): Flow<ExchangeRate?> =
        rates.map { list -> list.firstOrNull { it.source == source } }
}

private class FakeLiteSettingsRepository : SettingsRepository {
    private val settings = MutableStateFlow(UserSettings())
    override fun observeSettings(): Flow<UserSettings> = settings
    override suspend fun setThemeMode(mode: ThemeMode) {}
    override suspend fun setDefaultSource(source: RateSource) {}
    override suspend fun setAutoSyncEnabled(enabled: Boolean) {}
    override suspend fun setSyncInterval(minutes: Int) {}
    override suspend fun setDefaultProvider(providerId: String?) {}
    override suspend fun setSyncOnWifiOnly(enabled: Boolean) {}
    override suspend fun setWelcomeCompleted(completed: Boolean) {}
    override suspend fun setShowParallelRate(enabled: Boolean) {}
    override suspend fun setEnablePersistentNotification(enabled: Boolean) {}
    override suspend fun setHideUnofficialRate(enabled: Boolean) {}
    override suspend fun setCustomOfficialRate(rate: Double) {}
    override suspend fun setCustomParallelRate(rate: Double) {}
    override suspend fun setBetaAppearanceEnabled(enabled: Boolean) {}
    override suspend fun setAppearanceDensity(density: AppearanceDensity) {}
    override suspend fun setAppearanceTextScalePercent(percent: Int) {}
    override suspend fun setAppearanceOledBlack(enabled: Boolean) {}
    override suspend fun setAppearanceShowSecondaryDetails(enabled: Boolean) {}
}

private class FakeLiteSyncScheduler : SyncScheduler {
    var scheduledIntervalMinutes: Int? = null
        private set
    var scheduledWifiOnly: Boolean? = null
        private set

    override suspend fun schedulePeriodic(intervalMinutes: Int, wifiOnly: Boolean) {
        scheduledIntervalMinutes = intervalMinutes
        scheduledWifiOnly = wifiOnly
    }

    override suspend fun cancelPeriodic() {}
}

private class FakeLiteTimeProvider(
    var nowMillis: Long = 1_800_000_000_000L,
) : TimeProvider {
    override fun nowMillis(): Long = nowMillis
    override fun nowInstant(): Instant = Instant.ofEpochMilli(nowMillis)
    override fun today(): LocalDate = LocalDate.ofInstant(nowInstant(), zone())
    override fun zone(): ZoneId = ZoneId.of("America/Caracas")
}
