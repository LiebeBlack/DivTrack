package com.liebeblack.divtrack.lite

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liebeblack.divtrack.domain.model.ConversionDirection

private const val CLIPBOARD_LABEL = "DivTrack Lite"
private const val TABULAR_FIGURES = "tnum"

/**
 * DivTrack Lite: una pantalla con la tasa oficial y la calculadora.
 *
 * No hay pestañas, ajustes ni bienvenida. La columna está acotada a 520 dp para que en tablet
 * se lea como una tarjeta centrada y no como un formulario estirado.
 */
@Composable
fun LiteApp(viewModel: LiteViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val copyDoneMessage = stringResource(R.string.copy_done)

    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onResumed() }

    LaunchedEffect(viewModel, context, copyDoneMessage) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LiteEffect.CopyToClipboard -> {
                    copyToClipboard(
                        context = context,
                        text = buildLiteBreakdownText(context, effect.summary),
                    )
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = copyDoneMessage)
                }
            }
        }
    }

    LiteTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LiteScreen(
                state = state,
                snackbarHostState = snackbarHostState,
                onRefresh = viewModel::refresh,
                onAmountChanged = viewModel::onAmountChanged,
                onClearAmount = viewModel::clearAmount,
                onSwapDirection = viewModel::swapDirection,
                onCopyBreakdown = viewModel::copyBreakdown,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiteScreen(
    state: LiteUiState,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onAmountChanged: (String) -> Unit,
    onClearAmount: () -> Unit,
    onSwapDirection: () -> Unit,
    onCopyBreakdown: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = stringResource(R.string.lite_tagline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshing) {
                        if (state.isRefreshing) {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OfficialRateCard(
                    state = state,
                    onRetry = onRefresh,
                )
                CalculatorCard(
                    state = state,
                    onAmountChanged = onAmountChanged,
                    onClearAmount = onClearAmount,
                    onSwapDirection = onSwapDirection,
                    onCopyBreakdown = onCopyBreakdown,
                )
                Text(
                    text = stringResource(R.string.lite_disclaimer),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

        }
    }
}

@Composable
private fun OfficialRateCard(
    state: LiteUiState,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.lite_official_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .size(28.dp),
                    strokeWidth = 3.dp,
                )
            } else {
                Text(
                    text = state.valueText,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        lineHeight = TextUnit.Unspecified,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = TABULAR_FIGURES,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 20.sp,
                        maxFontSize = 34.sp,
                        stepSize = 0.5.sp,
                    ),
                )
            }

            state.providerText?.let { provider ->
                Text(
                    text = stringResource(R.string.rate_provider, provider),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            if ((state.updatedAtText != null) || state.isStale) {
                Text(
                    text = listOfNotNull(
                        state.updatedAtText?.let { updated ->
                            stringResource(R.string.rate_updated_at, updated)
                        },
                        if (state.isStale) stringResource(R.string.rate_stale_warning) else null,
                    ).joinToString(separator = " · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.isStale) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                )
            }

            state.checkedAtText?.let { checked ->
                Text(
                    text = stringResource(R.string.rate_checked_at, checked),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            if (state.syncErrorType != null && state.hasRate) {
                Text(
                    text = stringResource(
                        when (state.syncErrorType) {
                            LiteSyncError.OFFLINE -> R.string.lite_offline_cached
                            LiteSyncError.OTHER -> R.string.lite_sync_error_cached
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    textAlign = TextAlign.Center,
                )
            }

            if (!state.hasRate && !state.isLoading) {
                Text(
                    text = stringResource(R.string.lite_no_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                OutlinedButton(
                    onClick = onRetry,
                    enabled = !state.isRefreshing,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_retry),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalculatorCard(
    state: LiteUiState,
    onAmountChanged: (String) -> Unit,
    onClearAmount: () -> Unit,
    onSwapDirection: () -> Unit,
    onCopyBreakdown: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val directionLabel = stringResource(
        if (state.isUsdToBs) {
            R.string.calculator_direction_usd_to_bs
        } else {
            R.string.calculator_direction_bs_to_usd
        },
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.lite_calculator_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = directionLabel,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Text(
                text = stringResource(R.string.calculator_rate_line, state.valueText),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val prefix = if (state.isUsdToBs) "$" else "Bs."
            val amountLabel = stringResource(
                if (state.isUsdToBs) {
                    R.string.calculator_amount_usd
                } else {
                    R.string.calculator_amount_bs
                },
            )

            OutlinedTextField(
                value = state.inputText,
                onValueChange = onAmountChanged,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = "$prefix · $amountLabel",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_FIGURES,
                    textAlign = TextAlign.Center,
                ),
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { keyboardController?.hide() },
                ),
            )

            FilledTonalButton(
                onClick = onSwapDirection,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.large,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "${stringResource(R.string.action_swap_direction)} ($directionLabel)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ResultRow(
                        label = stringResource(R.string.result_mirror_bs),
                        value = state.totalBsText,
                        emphasized = state.isUsdToBs,
                    )
                    ResultRow(
                        label = stringResource(R.string.result_mirror_usd),
                        value = state.totalUsdText,
                        emphasized = !state.isUsdToBs,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onClearAmount,
                    enabled = state.inputText.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onCopyBreakdown,
                    enabled = state.canCopy,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(
                        text = stringResource(R.string.action_copy),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String, emphasized: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text = value,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineSmall.copy(
                lineHeight = TextUnit.Unspecified,
                fontWeight = if (emphasized) FontWeight.ExtraBold else FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 16.sp,
                maxFontSize = 24.sp,
                stepSize = 0.5.sp,
            ),
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(CLIPBOARD_LABEL, text))
}

private fun buildLiteBreakdownText(context: Context, summary: LiteBreakdownSummary): String {
    val directionLine = context.getString(
        when (summary.direction) {
            ConversionDirection.USD_TO_BS -> R.string.copy_direction_usd_to_bs
            ConversionDirection.BS_TO_USD -> R.string.copy_direction_bs_to_usd
        },
    )
    val amountLine = when (summary.direction) {
        ConversionDirection.USD_TO_BS ->
            context.getString(R.string.copy_amount_usd, summary.amountText)
        ConversionDirection.BS_TO_USD ->
            context.getString(R.string.copy_amount_bs, summary.amountText)
    }
    return listOf(
        context.getString(R.string.copy_title),
        directionLine,
        amountLine,
        context.getString(R.string.copy_rate, summary.rateText),
        context.getString(R.string.copy_total, summary.totalUsdText, summary.totalBsText),
    ).joinToString(separator = "\n")
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LiteScreenPreview() {
    LiteTheme {
        LiteScreen(
            state = LiteUiState(
                valueText = "52,40 Bs.",
                providerText = "DolarAPI",
                updatedAtText = "1 dic · 09:30",
                hasRate = true,
                isLoading = false,
                inputText = "100",
                totalBsText = "5.240,00 Bs.",
                totalUsdText = "100,00",
                canCopy = true,
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onRefresh = {},
            onAmountChanged = {},
            onClearAmount = {},
            onSwapDirection = {},
        ) {}
    }
}
