package com.liebeblack.divtrack.presentation.beta

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.presentation.R
import com.liebeblack.divtrack.presentation.calculator.CalculatorIntent
import com.liebeblack.divtrack.presentation.calculator.CalculatorUiState
import com.liebeblack.divtrack.presentation.common.TopSnackbarHost
import com.liebeblack.divtrack.presentation.common.labelRes
import com.liebeblack.divtrack.presentation.components.AmountField
import com.liebeblack.divtrack.presentation.components.SegmentedSelector
import com.liebeblack.divtrack.presentation.theme.DivTrackThemeTokens
import com.liebeblack.divtrack.presentation.theme.LocalBetaAppearance
import com.liebeblack.divtrack.presentation.theme.Spacing
import com.liebeblack.divtrack.presentation.theme.tabular

/**
 * Calculadora de la interfaz beta.
 *
 * Sigue el mismo criterio que el panel: columna centrada de 560 dp, jerarquía clara y cifras
 * contenidas. El total no usa `displayLarge`: con 130 % de escala o un móvil de 320 dp, una
 * cifra de 44 sp se corta. `headlineMedium` (24 sp) es grande, legible y adaptativa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BetaCalculatorScreen(
    state: CalculatorUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (CalculatorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalBetaAppearance.current
    val colors = DivTrackThemeTokens.colors

    val amountFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        amountFocusRequester.requestFocus()
        keyboardController?.show()
    }

    val sourceOptions = remember(state.rateOptions) {
        state.rateOptions.map { option -> option.source }
    }

    val accentColor = if (state.selectedSource == RateSource.OFICIAL) {
        colors.officialAccent
    } else {
        colors.parallelAccent
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.calculator_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                },
                actions = {
                    IconButton(
                        onClick = { onIntent(CalculatorIntent.Refresh) },
                        enabled = !state.isSyncing,
                    ) {
                        if (state.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = stringResource(R.string.action_refresh),
                            )
                        }
                    }
                    IconButton(onClick = { onIntent(CalculatorIntent.ClearAmount) }) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = stringResource(R.string.action_clear),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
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
                    SegmentedSelector(
                        options = sourceOptions,
                        selected = state.selectedSource,
                        onSelect = { source -> onIntent(CalculatorIntent.SelectSource(source)) },
                        label = { source -> stringResource(source.labelRes()) },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = buildString {
                            append(
                                stringResource(
                                    R.string.calculator_rate_line,
                                    state.selectedRateText,
                                ),
                            )
                            state.selectedRateAgeText?.takeIf { it.isNotEmpty() }?.let { age ->
                                append(" · ")
                                append(stringResource(R.string.rate_updated_at, age))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    AmountField(
                        value = state.inputText,
                        onValueChange = { value ->
                            onIntent(CalculatorIntent.AmountChanged(value))
                        },
                        label = if (state.isUsdToBs) {
                            stringResource(R.string.calculator_amount_usd)
                        } else {
                            stringResource(R.string.calculator_amount_bs)
                        },
                        prefix = if (state.isUsdToBs) "$" else "Bs.",
                        accentColor = accentColor,
                        focusRequester = amountFocusRequester,
                    )

                    Button(
                        onClick = { onIntent(CalculatorIntent.SwapDirection) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(
                            horizontal = Spacing.lg,
                            vertical = Spacing.md,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        Text(
                            text = stringResource(R.string.action_swap_direction),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    BetaResultCard(
                        totalBsText = state.totalBsText,
                        totalUsdText = state.totalUsdText,
                        accentColor = accentColor,
                    )

                    Button(
                        onClick = { onIntent(CalculatorIntent.CopyBreakdown) },
                        enabled = state.canCopy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        Icon(imageVector = Icons.Filled.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(Spacing.sm))
                        Text(text = stringResource(R.string.action_copy_breakdown))
                    }

                    val hintText = when {
                        !state.hasRate -> stringResource(R.string.calculator_no_rate)
                        !state.isAmountValid -> stringResource(R.string.calculator_hint)
                        else -> null
                    }

                    if (hintText != null) {
                        Text(
                            text = hintText,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.hasRate) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            textAlign = TextAlign.Center,
                        )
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

@Composable
private fun BetaResultCard(
    totalBsText: String,
    totalUsdText: String,
    accentColor: Color,
) {
    val appearance = LocalBetaAppearance.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = accentColor.copy(alpha = 0.28f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(appearance.cardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            BetaResultValue(
                label = stringResource(R.string.result_mirror_bs),
                value = totalBsText,
                color = accentColor,
                emphasized = true,
            )
            BetaResultValue(
                label = stringResource(R.string.result_mirror_usd),
                value = totalUsdText,
                color = MaterialTheme.colorScheme.onSurface,
                emphasized = false,
            )
        }
    }
}

@Composable
private fun BetaResultValue(
    label: String,
    value: String,
    color: Color,
    emphasized: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BetaAutoSizeValue(
            text = value,
            color = color,
            style = if (emphasized) {
                MaterialTheme.typography.headlineMedium.tabular().copy(
                    fontWeight = FontWeight.ExtraBold,
                )
            } else {
                MaterialTheme.typography.titleLarge.tabular().copy(
                    fontWeight = FontWeight.Bold,
                )
            },
            maxSp = if (emphasized) 24f else 19f,
            minSp = if (emphasized) 17f else 15f,
        )
    }
}
