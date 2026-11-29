package com.liebeblack.divtrack.presentation.beta

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.TrendDirection
import com.liebeblack.divtrack.presentation.R
import com.liebeblack.divtrack.presentation.common.TopSnackbarHost
import com.liebeblack.divtrack.presentation.common.asString
import com.liebeblack.divtrack.presentation.common.labelRes
import com.liebeblack.divtrack.presentation.common.openNetworkSettings
import com.liebeblack.divtrack.presentation.components.ErrorState
import com.liebeblack.divtrack.presentation.components.SpreadChip
import com.liebeblack.divtrack.presentation.components.TrendArrow
import com.liebeblack.divtrack.presentation.dashboard.DashboardIntent
import com.liebeblack.divtrack.presentation.dashboard.DashboardUiState
import com.liebeblack.divtrack.presentation.dashboard.RateUiModel
import com.liebeblack.divtrack.presentation.theme.DivTrackThemeTokens
import com.liebeblack.divtrack.presentation.theme.LocalBetaAppearance
import com.liebeblack.divtrack.presentation.theme.Spacing
import com.liebeblack.divtrack.presentation.theme.tabular

/**
 * Panel de la interfaz beta.
 *
 * Reglas de esta piel:
 *
 * - **Centrada y contenida**: una sola columna de 560 dp como máximo. En tablet se ve una
 *   tarjeta centrada, no un panel estirado de borde a borde.
 * - **Sin cifras gigantes**: la tasa oficial usa `displaySmall` (30 sp), no los 72 sp del
 *   diseño anterior. Grande y legible, sin romper en pantallas estrechas ni con la escala de
 *   texto al 130 %.
 * - **Una frase de marca** bajo la barra y una tarjeta protagonista; todo lo secundario
 *   (proveedor, fecha, tendencia, aviso legal) se puede ocultar desde Ajustes.
 * - **Mismos estados que la pantalla clásica**: carga, error con reintento, sin conexión,
 *   dato rancio, caché reconstruida y paralela sin datos. La beta no inventa un camino nuevo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BetaDashboardScreen(
    state: DashboardUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (DashboardIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalBetaAppearance.current
    val context = LocalContext.current

    val officialRate = remember(state.rates) {
        state.rates.firstOrNull { rate -> rate.source == RateSource.OFICIAL }
    }
    val parallelRate = remember(state.rates) {
        state.rates.firstOrNull { rate -> rate.source == RateSource.PARALELO }
    }
    val errorMessage = remember(state.errorText, context) {
        state.errorText?.asString(context)
    }

    val onRetry = remember(onIntent) { { onIntent(DashboardIntent.Retry) } }
    val onRefresh = remember(onIntent) { { onIntent(DashboardIntent.Refresh) } }
    val onOpenNetworkSettings = remember(context) { { context.openNetworkSettings() } }

    Scaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.dashboard_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isRefreshing && !state.isLoading,
                    ) {
                        if (state.isRefreshing || state.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.action_refresh),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = Spacing.lg,
                            end = Spacing.lg,
                            top = padding.calculateTopPadding() + Spacing.md,
                            bottom = padding.calculateBottomPadding() + Spacing.xl,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(appearance.sectionGap),
                    ) {
                        BetaHeader()

                        if (state.isLoading && !state.hasData) {
                            BetaLoading()
                        } else {
                            BetaNotices(
                                state = state,
                                parallelMissing = state.showParallelRate && parallelRate == null,
                                errorMessage = errorMessage,
                            )

                            if (officialRate == null && !state.hasData) {
                                ErrorState(
                                    message = errorMessage
                                        ?: stringResource(R.string.msg_offline_no_data),
                                    retryLabel = stringResource(R.string.action_retry),
                                    onRetry = onRetry,
                                    secondaryLabel = if (state.isConnectivityProblem) {
                                        stringResource(R.string.action_open_network_settings)
                                    } else {
                                        null
                                    },
                                    onSecondaryAction = if (state.isConnectivityProblem) {
                                        onOpenNetworkSettings
                                    } else {
                                        null
                                    },
                                )
                            }
                        }

                        BetaOfficialCard(
                            rate = officialRate,
                            isLoading = state.isLoading,
                            showDetails = appearance.showSecondaryDetails,
                        )

                        if (!state.isLoading && state.showParallelRate && parallelRate != null) {
                            BetaParallelCard(
                                rate = parallelRate,
                                showDetails = appearance.showSecondaryDetails,
                            )
                        }

                        if (
                            !state.isLoading &&
                            state.showParallelRate &&
                            officialRate != null &&
                            parallelRate != null
                        ) {
                            SpreadChip(
                                percentText = state.spreadPercentText,
                                absoluteText = state.spreadAbsoluteText,
                            )
                        }

                        if (!state.isLoading && state.hasData && appearance.showSecondaryDetails) {
                            Text(
                                text = stringResource(R.string.dashboard_disclaimer),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            TopSnackbarHost(
                hostState = snackbarHostState,
                topPadding = padding.calculateTopPadding(),
            )
        }
    }
}

/** Marca + frase, en dos líneas centradas. La píldora BETA deja claro que es opcional. */
@Composable
private fun BetaHeader() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
            shape = CircleShape,
        ) {
            Text(
                text = stringResource(R.string.beta_badge),
                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = stringResource(R.string.beta_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BetaLoading() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        Text(
            text = stringResource(R.string.loading_rates),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Tarjeta protagonista: etiqueta, cifra y —si el usuario quiere— procedencia y tendencia. */
@Composable
private fun BetaOfficialCard(
    rate: RateUiModel?,
    isLoading: Boolean,
    showDetails: Boolean,
) {
    val appearance = LocalBetaAppearance.current
    val colors = DivTrackThemeTokens.colors
    val accent = colors.officialAccent

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.officialSurface,
        border = BorderStroke(1.5.dp, colors.officialBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(appearance.cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(
                    R.string.rate_card_title,
                    stringResource(RateSource.OFICIAL.labelRes()),
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    color = accent,
                    strokeWidth = 3.dp,
                )
            } else {
                BetaAutoSizeValue(
                    text = rate?.valueText ?: "—",
                    color = accent,
                    style = MaterialTheme.typography.displaySmall.tabular().copy(
                        letterSpacing = (-0.4).sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    maxSp = 30f,
                    minSp = 20f,
                )
            }

            if (showDetails && rate != null && !isLoading) {
                if (rate.deltaText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        val trendColor = when (rate.trend) {
                            TrendDirection.UP -> colors.trendUp
                            TrendDirection.DOWN -> colors.trendDown
                            TrendDirection.FLAT -> colors.trendFlat
                        }
                        TrendArrow(
                            direction = rate.trend,
                            arrowSize = 11.dp,
                            tint = trendColor,
                        )
                        Text(
                            text = rate.deltaText,
                            style = MaterialTheme.typography.labelMedium,
                            color = trendColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                BetaRateMeta(rate)
            }
        }
    }
}

/** Tasa paralela, deliberadamente secundaria: la jerarquía pertenece al oficial. */
@Composable
private fun BetaParallelCard(rate: RateUiModel, showDetails: Boolean) {
    val appearance = LocalBetaAppearance.current
    val colors = DivTrackThemeTokens.colors

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(appearance.cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = stringResource(
                    R.string.rate_card_title,
                    stringResource(RateSource.PARALELO.labelRes()),
                ),
                style = MaterialTheme.typography.labelLarge,
                color = colors.parallelMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BetaAutoSizeValue(
                text = rate.valueText,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.headlineMedium.tabular(),
                maxSp = 24f,
                minSp = 18f,
            )
            if (showDetails) {
                BetaRateMeta(rate)
            }
        }
    }
}

/**
 * Procedencia y fecha de publicación de una tasa. Las dos tarjetas lo pintan igual, así que
 * vive una sola vez aquí y no duplicado en cada una.
 */
@Composable
private fun BetaRateMeta(rate: RateUiModel) {
    Text(
        text = stringResource(R.string.rate_provider, rate.providerText),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )

    val updatedAt = rate.updatedAtText
    if (updatedAt != null || rate.isStale) {
        Text(
            text = listOfNotNull(
                updatedAt?.let { text ->
                    stringResource(R.string.rate_updated_at, text)
                },
                if (rate.isStale) stringResource(R.string.rate_stale_warning) else null,
            ).joinToString(separator = " · "),
            style = MaterialTheme.typography.labelSmall,
            color = if (rate.isStale) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Avisos persistentes, uno por causa. Se apilan solo cuando de verdad hay algo que contar,
 * así la beta no se llena de cajas: la tarjeta del oficial sigue siendo lo primero.
 */
@Composable
private fun BetaNotices(
    state: DashboardUiState,
    parallelMissing: Boolean,
    errorMessage: String?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (state.cacheRebuilt) {
            BetaNotice(message = stringResource(R.string.msg_cache_rebuilt))
        }
        if (state.isOffline && state.hasData) {
            BetaNotice(
                message = errorMessage ?: stringResource(R.string.msg_offline_showing_cache),
            )
        }
        if (state.hasStaleData) {
            BetaNotice(message = stringResource(R.string.msg_stale_data))
        }
        if (!state.isLoading && state.hasData && parallelMissing) {
            BetaNotice(message = stringResource(R.string.msg_parallel_missing))
        }
    }
}

@Composable
private fun BetaNotice(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                // Ámbar, no rojo: son avisos de contexto (caché, dato rancio), no fallos.
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = message,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.sm),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
