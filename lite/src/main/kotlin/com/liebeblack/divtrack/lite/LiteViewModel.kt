package com.liebeblack.divtrack.lite

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.core.common.time.TimeProvider
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import com.liebeblack.divtrack.core.common.utils.NumberParsing
import com.liebeblack.divtrack.domain.model.ConversionDirection
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.usecase.CalculateConversionUseCase
import com.liebeblack.divtrack.domain.usecase.ObserveRatesUseCase
import com.liebeblack.divtrack.domain.usecase.SyncRatesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Todo lo que pinta Lite, ya formateado: el oficial, su procedencia y la conversión. */
@Immutable
data class LiteUiState(
    val valueText: String = "—",
    val providerText: String? = null,
    val updatedAtText: String? = null,
    val isStale: Boolean = false,
    val hasRate: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val inputText: String = "",
    val direction: ConversionDirection = ConversionDirection.USD_TO_BS,
    val totalBsText: String = "—",
    val totalUsdText: String = "—",
) {
    val isUsdToBs: Boolean get() = direction == ConversionDirection.USD_TO_BS
}

/**
 * Estado de la app lite.
 *
 * Una sola tasa (la oficial), una sola pantalla y sin preferencias: el cálculo es automático
 * en cada tecla, igual que en la app completa, porque comparte el mismo caso de uso.
 */
@HiltViewModel
class LiteViewModel @Inject constructor(
    observeRates: ObserveRatesUseCase,
    private val syncRates: SyncRatesUseCase,
    private val calculateConversion: CalculateConversionUseCase,
    private val timeProvider: TimeProvider,
) : ViewModel() {

    private val _state = MutableStateFlow(LiteUiState())
    val state: StateFlow<LiteUiState> = _state.asStateFlow()

    private var officialRate: ExchangeRate? = null
    private var refreshJob: Job? = null
    private var lastAttemptMillis = 0L

    init {
        viewModelScope.launch {
            observeRates().collect { rates ->
                officialRate = rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }
                _state.update { it.copy(isLoading = false) }
                recalculate()
            }
        }
        refresh()
    }

    fun onAmountChanged(value: String) {
        _state.update { it.copy(inputText = NumberParsing.sanitizeAmountInput(value)) }
        recalculate()
    }

    fun swapDirection() {
        _state.update { current ->
            current.copy(
                direction = when (current.direction) {
                    ConversionDirection.USD_TO_BS -> ConversionDirection.BS_TO_USD
                    ConversionDirection.BS_TO_USD -> ConversionDirection.USD_TO_BS
                },
            )
        }
        recalculate()
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        lastAttemptMillis = timeProvider.nowMillis()
        _state.update { it.copy(isRefreshing = true) }
        refreshJob = viewModelScope.launch {
            try {
                when (syncRates()) {
                    is Result.Success -> _state.update { it.copy(isOffline = false) }
                    is Result.Error -> _state.update { it.copy(isOffline = true) }
                    Result.Loading -> Unit
                }
            } finally {
                _state.update { it.copy(isRefreshing = false, isLoading = false) }
            }
        }
    }

    /** Volver a Lite después de un rato no debe dejar la tasa de la mañana en pantalla. */
    fun onResumed() {
        val isOld = timeProvider.nowMillis() - lastAttemptMillis >=
            AppConstants.RATE_RESUME_REFRESH_AFTER_MILLIS
        if (isOld || _state.value.isOffline) refresh()
    }

    private fun recalculate() {
        val rate = officialRate
        val current = _state.value
        val conversion = calculateConversion(
            direction = current.direction,
            source = RateSource.OFICIAL,
            rate = rate?.value,
            rawAmount = current.inputText,
        )
        _state.value = current.copy(
            valueText = rate?.let { CurrencyFormatters.bolivars(it.value) } ?: "—",
            providerText = rate?.providerId,
            updatedAtText = rate?.updatedAtMillis?.let(::formatTimestamp),
            isStale = rate?.isStale(timeProvider.nowMillis()) == true,
            hasRate = rate != null,
            totalBsText = conversion?.let { CurrencyFormatters.bolivars(it.bsAmount) } ?: "—",
            totalUsdText = conversion?.let { CurrencyFormatters.amount(it.usdAmount) } ?: "—",
        )
    }

    private fun formatTimestamp(millis: Long): String? =
        runCatching { CurrencyFormatters.timestamp(Instant.ofEpochMilli(millis)) }.getOrNull()
}
