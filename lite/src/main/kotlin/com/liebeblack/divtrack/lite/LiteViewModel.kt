package com.liebeblack.divtrack.lite

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.liebeblack.divtrack.core.common.error.DataError
import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.core.common.time.TimeProvider
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import com.liebeblack.divtrack.core.common.utils.NumberParsing
import com.liebeblack.divtrack.domain.model.ConversionDirection
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.usecase.CalculateConversionUseCase
import com.liebeblack.divtrack.domain.usecase.EnsureSyncScheduledUseCase
import com.liebeblack.divtrack.domain.usecase.ObserveRatesUseCase
import com.liebeblack.divtrack.domain.usecase.SyncRatesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LiteSyncError {
    OFFLINE,
    OTHER,
}

@Immutable
data class LiteBreakdownSummary(
    val direction: ConversionDirection,
    val amountText: String,
    val rateText: String,
    val totalBsText: String,
    val totalUsdText: String,
)

sealed interface LiteEffect {
    data class CopyToClipboard(val summary: LiteBreakdownSummary) : LiteEffect
}

/** Todo lo que pinta Lite, ya formateado: el oficial, su procedencia y la conversión. */
@Immutable
data class LiteUiState(
    val valueText: String = "—",
    val providerText: String? = null,
    val updatedAtText: String? = null,
    /** Cuándo comprobó la app la tasa ("Comprobada 30 sep · 21:01"). */
    val checkedAtText: String? = null,
    val isStale: Boolean = false,
    val hasRate: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val syncErrorType: LiteSyncError? = null,
    val inputText: String = "",
    val direction: ConversionDirection = ConversionDirection.USD_TO_BS,
    val totalBsText: String = "—",
    val totalUsdText: String = "—",
    val canCopy: Boolean = false,
) {
    val isUsdToBs: Boolean get() = direction == ConversionDirection.USD_TO_BS
    val isOffline: Boolean get() = syncErrorType == LiteSyncError.OFFLINE
}

/**
 * Estado de la app lite.
 *
 * Una sola tasa (la oficial), una sola pantalla y sincronización automática en segundo plano
 * mediante WorkManager (`EnsureSyncScheduledUseCase`). Todas las entradas se combinan de
 * forma reactiva para evitar condiciones de carrera entre Room, red y teclado.
 */
@HiltViewModel
class LiteViewModel @Inject constructor(
    observeRates: ObserveRatesUseCase,
    private val syncRates: SyncRatesUseCase,
    private val ensureSyncScheduled: EnsureSyncScheduledUseCase,
    private val calculateConversion: CalculateConversionUseCase,
    private val timeProvider: TimeProvider,
) : ViewModel() {

    private val officialRate = MutableStateFlow<ExchangeRate?>(null)
    private val hasInitialCacheEmission = MutableStateFlow(false)
    private val inputText = MutableStateFlow("")
    private val direction = MutableStateFlow(ConversionDirection.USD_TO_BS)
    private val isRefreshing = MutableStateFlow(false)
    private val syncErrorType = MutableStateFlow<LiteSyncError?>(null)

    private val _effects = MutableSharedFlow<LiteEffect>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val effects: SharedFlow<LiteEffect> = _effects.asSharedFlow()

    private var refreshJob: Job? = null
    private var lastAttemptMillis = 0L
    private var lastAttemptFailed = false

    private val rateInputs = combine(
        officialRate,
        hasInitialCacheEmission,
        isRefreshing,
        syncErrorType,
    ) { rate, hasCache, refreshing, errorType ->
        RateInputs(
            rate = rate,
            hasCache = hasCache,
            isRefreshing = refreshing,
            syncErrorType = errorType,
        )
    }

    val state: StateFlow<LiteUiState> = combine(
        rateInputs,
        inputText,
        direction,
    ) { rateState, rawInput, currentDirection ->
        buildState(
            rateState = rateState,
            rawInput = rawInput,
            direction = currentDirection,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = LiteUiState(),
    )

    init {
        viewModelScope.launch { ensureSyncScheduled() }

        viewModelScope.launch {
            observeRates().collect { rates ->
                officialRate.value = rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }
                hasInitialCacheEmission.value = true
            }
        }

        refresh()
    }

    fun onAmountChanged(value: String) {
        inputText.value = NumberParsing.sanitizeAmountInput(
            raw = value,
            maxDecimals = MAX_DECIMALS,
            maxIntegerDigits = MAX_INTEGER_DIGITS,
        )
    }

    fun clearAmount() {
        inputText.value = ""
    }

    fun swapDirection() {
        direction.value = when (direction.value) {
            ConversionDirection.USD_TO_BS -> ConversionDirection.BS_TO_USD
            ConversionDirection.BS_TO_USD -> ConversionDirection.USD_TO_BS
        }
    }

    fun copyBreakdown() {
        val current = state.value
        if (!current.canCopy) return
        viewModelScope.launch {
            _effects.emit(
                LiteEffect.CopyToClipboard(
                    summary = LiteBreakdownSummary(
                        direction = current.direction,
                        amountText = current.inputText,
                        rateText = current.valueText,
                        totalBsText = current.totalBsText,
                        totalUsdText = current.totalUsdText,
                    ),
                ),
            )
        }
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        lastAttemptMillis = timeProvider.nowMillis()
        isRefreshing.value = true
        refreshJob = viewModelScope.launch {
            try {
                // Sin segundo cronómetro: el repositorio ya acota la pasada completa (red +
                // escritura) con su propio `withTimeoutOrNull` de 15 s. Este de 30 s era código
                // muerto y, si llegara a dispararse, informaría un timeout falso con la red ya
                // respondida. Es la misma corrección que se aplicó a la calculadora.
                val result = syncRates()

                when (result) {
                    is Result.Success -> {
                        lastAttemptFailed = false
                        syncErrorType.value = null
                    }

                    is Result.Error -> {
                        lastAttemptFailed = true
                        syncErrorType.value = if (result.error is DataError.Network) {
                            LiteSyncError.OFFLINE
                        } else {
                            LiteSyncError.OTHER
                        }
                    }

                    Result.Loading -> Unit
                }
            } finally {
                isRefreshing.value = false
            }
        }
    }

    /**
     * Volver a Lite después de un rato no debe dejar la tasa de la mañana en pantalla,
     * aunque respeta el trabajo reciente del worker en segundo plano.
     */
    fun onResumed() {
        val now = timeProvider.nowMillis()
        val rate = officialRate.value
        val newestCheck = maxOf(lastAttemptMillis, rate?.fetchedAtMillis ?: 0L)
        val isOld = now - newestCheck >= AppConstants.RATE_RESUME_REFRESH_AFTER_MILLIS
        if (isOld || lastAttemptFailed || rate == null) refresh()
    }

    private fun buildState(
        rateState: RateInputs,
        rawInput: String,
        direction: ConversionDirection,
    ): LiteUiState {
        val rate = rateState.rate
        val conversion = calculateConversion(
            direction = direction,
            source = RateSource.OFICIAL,
            rate = rate?.value,
            rawAmount = rawInput,
        )
        val isLoading = rate == null && (!rateState.hasCache || rateState.isRefreshing)

        return LiteUiState(
            valueText = rate?.let { CurrencyFormatters.bolivars(it.value) } ?: "—",
            providerText = rate?.providerId,
            // `publishedAt` no inventa una hora cuando el proveedor solo manda el día.
            updatedAtText = rate?.updatedAtMillis?.let(::formatPublishedAt),
            checkedAtText = rate?.fetchedAtMillis?.takeIf { millis -> millis > 0L }
                ?.let(::formatTimestamp),
            isStale = rate?.isStale(timeProvider.nowMillis()) == true,
            hasRate = rate != null,
            isLoading = isLoading,
            isRefreshing = rateState.isRefreshing,
            syncErrorType = rateState.syncErrorType,
            inputText = rawInput,
            direction = direction,
            totalBsText = conversion?.let { CurrencyFormatters.bolivars(it.bsAmount) } ?: "—",
            totalUsdText = conversion?.let { CurrencyFormatters.amount(it.usdAmount) } ?: "—",
            canCopy = conversion?.hasAmount == true,
        )
    }

    private fun formatTimestamp(millis: Long): String? =
        runCatching { CurrencyFormatters.timestamp(Instant.ofEpochMilli(millis)) }.getOrNull()

    private fun formatPublishedAt(millis: Long): String? =
        runCatching { CurrencyFormatters.publishedAt(Instant.ofEpochMilli(millis)) }.getOrNull()

    private data class RateInputs(
        val rate: ExchangeRate?,
        val hasCache: Boolean,
        val isRefreshing: Boolean,
        val syncErrorType: LiteSyncError?,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MAX_DECIMALS = 2
        const val MAX_INTEGER_DIGITS = 12
    }
}
