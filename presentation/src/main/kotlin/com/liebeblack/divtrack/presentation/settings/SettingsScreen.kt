package com.liebeblack.divtrack.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liebeblack.divtrack.core.common.utils.CurrencyFormatters
import com.liebeblack.divtrack.core.common.utils.NumberParsing
import com.liebeblack.divtrack.domain.model.AppearanceDensity
import com.liebeblack.divtrack.domain.model.ProviderStatus
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.ThemeMode
import com.liebeblack.divtrack.presentation.R
import com.liebeblack.divtrack.presentation.common.CollectEffects
import com.liebeblack.divtrack.presentation.common.TopSnackbarHost
import com.liebeblack.divtrack.presentation.common.asString
import com.liebeblack.divtrack.presentation.common.labelRes
import com.liebeblack.divtrack.presentation.common.openUrl
import com.liebeblack.divtrack.presentation.components.SegmentedSelector
import com.liebeblack.divtrack.presentation.components.SettingsSwitchRow
import com.liebeblack.divtrack.presentation.theme.Spacing
import com.liebeblack.divtrack.presentation.theme.LocalBetaAppearance
import java.time.Instant

@Composable
fun SettingsRoute(
    appVersion: String,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val onIntent = remember(viewModel) { viewModel::onIntent }
    val onCheckProviders = remember(viewModel) { viewModel::onCheckProviders }

    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is SettingsEffect.ShowMessage ->
                snackbarHostState.showSnackbar(message = effect.text.asString(context))
        }
    }

    SettingsScreen(
        state = state,
        appVersion = appVersion,
        snackbarHostState = snackbarHostState,
        onIntent = onIntent,
        onCheckProviders = onCheckProviders,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    onIntent: (SettingsIntent) -> Unit,
    modifier: Modifier = Modifier,
    appVersion: String = "",
    onCheckProviders: () -> Unit = {},
) {
    val appearance = LocalBetaAppearance.current

    Scaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(title = { Text(text = stringResource(R.string.settings_title)) })
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = padding.calculateTopPadding() + Spacing.sm,
                        bottom = padding.calculateBottomPadding() + Spacing.xl,
                    ),
                verticalArrangement = Arrangement.spacedBy(
                    if (appearance.enabled) appearance.sectionGap else Spacing.lg,
                ),
            ) {
                SettingsCard(
                    title = stringResource(R.string.settings_theme),
                    helper = stringResource(R.string.settings_theme_helper),
                ) {
                    SegmentedSelector(
                        options = ThemeMode.entries,
                        selected = state.themeMode,
                        onSelect = { mode -> onIntent(SettingsIntent.SelectTheme(mode)) },
                        label = { mode -> stringResource(mode.labelRes()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.beta_appearance_title),
                    helper = stringResource(R.string.beta_appearance_helper),
                    checked = state.betaAppearanceEnabled,
                    onCheckedChange = { enabled ->
                        onIntent(SettingsIntent.SetBetaAppearance(enabled))
                    },
                )

                if (state.betaAppearanceEnabled) {
                    SettingsCard(
                        title = stringResource(R.string.beta_customization_title),
                        helper = stringResource(R.string.beta_customization_helper),
                    ) {
                        Text(
                            text = stringResource(R.string.beta_density),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        SegmentedSelector(
                            options = AppearanceDensity.entries,
                            selected = state.appearanceDensity,
                            onSelect = { density ->
                                onIntent(SettingsIntent.SetAppearanceDensity(density))
                            },
                            label = { density -> stringResource(density.labelRes()) },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Text(
                            text = stringResource(R.string.beta_text_scale),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        SegmentedSelector(
                            options = BetaTextScales,
                            selected = state.appearanceTextScalePercent,
                            onSelect = { percent ->
                                onIntent(SettingsIntent.SetAppearanceTextScale(percent))
                            },
                            label = { percent -> "$percent %" },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        BetaSwitchLine(
                            title = stringResource(R.string.beta_oled_title),
                            helper = stringResource(R.string.beta_oled_helper),
                            checked = state.appearanceOledBlack,
                            onCheckedChange = { enabled ->
                                onIntent(SettingsIntent.SetAppearanceOledBlack(enabled))
                            },
                        )

                        BetaSwitchLine(
                            title = stringResource(R.string.beta_details_title),
                            helper = stringResource(R.string.beta_details_helper),
                            checked = state.appearanceShowSecondaryDetails,
                            onCheckedChange = { enabled ->
                                onIntent(SettingsIntent.SetAppearanceShowSecondaryDetails(enabled))
                            },
                        )

                        TextButton(
                            onClick = { onIntent(SettingsIntent.ResetAppearance) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = stringResource(R.string.beta_reset))
                        }
                    }
                }

                SettingsCard(
                    title = stringResource(R.string.settings_default_source),
                    helper = stringResource(R.string.settings_default_source_helper),
                ) {
                    SegmentedSelector(
                        options = RateSource.ordered(),
                        selected = state.defaultSource,
                        onSelect = { source -> onIntent(SettingsIntent.SelectDefaultSource(source)) },
                        label = { source -> stringResource(source.labelRes()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_show_parallel_rate),
                    helper = stringResource(R.string.settings_show_parallel_rate_helper),
                    checked = state.showParallelRate,
                    onCheckedChange = { enabled ->
                        onIntent(SettingsIntent.SetShowParallelRate(enabled))
                    },
                )

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_persistent_notification),
                    helper = stringResource(R.string.settings_persistent_notification_helper),
                    checked = state.enablePersistentNotification,
                    onCheckedChange = { enabled ->
                        onIntent(SettingsIntent.SetEnablePersistentNotification(enabled))
                    },
                )

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_hide_unofficial_rate),
                    helper = stringResource(R.string.settings_hide_unofficial_rate_helper),
                    checked = state.hideUnofficialRate,
                    onCheckedChange = { enabled ->
                        onIntent(SettingsIntent.SetHideUnofficialRate(enabled))
                    },
                )

                SettingsCard(
                    title = stringResource(R.string.settings_custom_rates),
                    helper = stringResource(R.string.settings_custom_rates_helper),
                ) {
                    CustomRateField(
                        value = state.customOfficialRate,
                        label = stringResource(R.string.settings_custom_official_rate),
                        onCommit = { rate -> onIntent(SettingsIntent.SetCustomOfficialRate(rate)) },
                    )

                    Spacer(modifier = Modifier.height(Spacing.sm))

                    CustomRateField(
                        value = state.customParallelRate,
                        label = stringResource(R.string.settings_custom_parallel_rate),
                        onCommit = { rate -> onIntent(SettingsIntent.SetCustomParallelRate(rate)) },
                    )
                }

                SettingsCard(
                    title = stringResource(R.string.settings_provider),
                    helper = stringResource(R.string.settings_provider_helper),
                ) {
                    SegmentedSelector(
                        options = ProviderOptions,
                        selected = state.defaultProviderId ?: AUTOMATIC_PROVIDER_ID,
                        onSelect = { providerId ->
                            onIntent(
                                SettingsIntent.SelectProvider(
                                    providerId.takeUnless { it == AUTOMATIC_PROVIDER_ID },
                                ),
                            )
                        },
                        label = { providerId -> stringResource(providerLabelRes(providerId)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_sync),
                    helper = stringResource(R.string.settings_auto_sync_helper),
                    checked = state.autoSyncEnabled,
                    onCheckedChange = { enabled -> onIntent(SettingsIntent.SetAutoSync(enabled)) },
                )

                // La frecuencia y el ajuste de red solo se ofrecen si la sincronización está
                // encendida: un control activo que no hace nada es peor que no mostrarlo.
                if (state.autoSyncEnabled) {
                    SettingsCard(title = stringResource(R.string.settings_interval)) {
                        SegmentedSelector(
                            options = SyncIntervalOptions,
                            selected = state.syncIntervalMinutes,
                            onSelect = { minutes -> onIntent(SettingsIntent.SetSyncInterval(minutes)) },
                            label = { minutes ->
                                if (minutes % 60 == 0) {
                                    stringResource(R.string.settings_interval_hours, minutes / 60)
                                } else {
                                    stringResource(R.string.settings_interval_minutes, minutes)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_wifi_only),
                        helper = stringResource(R.string.settings_wifi_only_helper),
                        checked = state.syncOnWifiOnly,
                        onCheckedChange = { enabled -> onIntent(SettingsIntent.SetWifiOnly(enabled)) },
                    )
                }

                ProvidersStatusCard(
                    state = state,
                    onCheckProviders = onCheckProviders,
                )

                AboutCard(appVersion = appVersion)
            }
        }
        TopSnackbarHost(
            hostState = snackbarHostState,
            topPadding = padding.calculateTopPadding(),
        )
    }
}

/**
 * Diagnóstico de fuentes: un botón que consulta las tres APIs de verdad y pinta el
 * resultado por proveedor. Se muestra qué rate trajo cada una, para que el usuario pueda
 * distinguir "está caído" de "respondió pero sin tasas útiles".
 */
@Composable
private fun ProvidersStatusCard(
    state: SettingsUiState,
    onCheckProviders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsCard(
        title = stringResource(R.string.settings_providers_status_title),
        helper = stringResource(R.string.settings_providers_status_helper),
        modifier = modifier,
    ) {
        Button(
            onClick = onCheckProviders,
            enabled = !state.isCheckingProviders,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.isCheckingProviders) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(Spacing.sm))
            }
            Text(
                text = stringResource(
                    if (state.isCheckingProviders) {
                        R.string.settings_providers_checking
                    } else {
                        R.string.settings_providers_check_now
                    },
                ),
            )
        }

        val diagnostics = state.providerDiagnostics
        if (diagnostics != null) {
            diagnostics.statuses.forEach { status ->
                ProviderStatusRow(status = status)
            }
        }
    }
}

@Composable
private fun ProviderStatusRow(status: ProviderStatus, modifier: Modifier = Modifier) {
    val dotColor = if (status.isOk) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }
    val sourcesText = when {
        status.sources.isEmpty() -> stringResource(R.string.provider_sources_none)
        // Las etiquetas se resuelven con `map` (lambda inline, conserva el contexto
        // composable): `stringResource` dentro del lambda de `joinToString` no compila
        // porque su `transform` no es inline.
        else -> status.sources
            .map { sourceKey ->
                RateSource.fromKey(sourceKey)?.let { stringResource(it.labelRes()) } ?: sourceKey
            }
            .joinToString(separator = " · ")
    }
    // La edad del dato es parte del diagnóstico: "OK" con un dato de ayer es justamente
    // el caso del banco que dejó de publicar, y así se lee.
    val lastUpdatedText = status.lastUpdatedAtMillis?.let { millis ->
        runCatching { CurrencyFormatters.timestamp(Instant.ofEpochMilli(millis)) }.getOrNull()
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Surface(
                    modifier = Modifier.size(8.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                    color = dotColor,
                ) {}
                Spacer(modifier = Modifier.width(Spacing.sm))
                Text(
                    text = status.providerId,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = sourcesText,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (status.isOk) {
                Text(
                    text = lastUpdatedText
                        ?.let { fresh -> stringResource(R.string.provider_last_data, fresh) }
                        ?: stringResource(R.string.provider_no_timestamp),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Campo de tasa manual con estado de texto propio.
 *
 * Por qué no se pinta directamente `state.customOfficialRate`: el valor persistido es un
 * `Double` y volver a formatearlo en cada tecla rompe la escritura ("3" se convertía en
 * "3.0", "0," desaparecía y el cursor saltaba). Aquí el texto vive en el composable y solo se
 * valida y se persiste al confirmar (IME «Listo» o al perder el foco), así que tampoco se
 * escribe en DataStore una vez por pulsación.
 *
 * Un campo vacío (o un 0) significa "usar el valor automático"; un texto que no es un número
 * válido se marca como error y **no** se persiste.
 */
@Composable
private fun CustomRateField(
    value: Double,
    label: String,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable(value) {
        mutableStateOf(
            if (value > 0.0) NumberParsing.formatForInput(value, MAX_CUSTOM_RATE_DECIMALS) else "",
        )
    }
    var isError by rememberSaveable { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    // El tipo explícito importa: sin él, el `when` es la última expresión de la lambda y el
    // compilador intenta usarlo como valor (y exigiría un `else`).
    val commit: () -> Unit = {
        val parsed = NumberParsing.parseAmountOrNull(text)
        when {
            text.isBlank() -> {
                isError = false
                if (value != 0.0) onCommit(0.0)
            }

            parsed == null || !parsed.isFinite() || parsed < 0.0 -> isError = true

            else -> {
                isError = false
                if (parsed != value) onCommit(parsed)
            }
        }
    }

    // Salir de la pantalla (cambiar de pestaña, por ejemplo) puede desmontar el nodo sin un
    // evento de pérdida de foco. Se confirma también al salir, con la última versión de
    // `commit`, para no perder lo escrito.
    val currentCommit by rememberUpdatedState(commit)
    DisposableEffect(Unit) {
        onDispose { currentCommit() }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            // Solo se admiten dígitos y separadores: pegar "Bs. 866,56" funciona y pegar
            // texto libre no ensucia el campo.
            text = raw.filter { character ->
                character.isDigit() || character == ',' || character == '.'
            }
            if (isError) isError = false
        },
        label = { Text(text = label) },
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focusState ->
                if (hadFocus && !focusState.isFocused) commit()
                hadFocus = focusState.isFocused
            },
        singleLine = true,
        isError = isError,
        supportingText = {
            Text(
                text = stringResource(
                    if (isError) {
                        R.string.settings_custom_rate_invalid
                    } else {
                        R.string.settings_custom_rate_automatic
                    },
                ),
            )
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                commit()
                focusManager.clearFocus()
            },
        ),
    )
}

/** Tarjeta de sección con título, explicación opcional y contenido. */
@Composable
private fun BetaSwitchLine(
    title: String,
    helper: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = helper,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Tarjeta de sección con título, explicación opcional y contenido. */
@Composable
private fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    helper: String? = null,
    content: @Composable () -> Unit,
) {
    val appearance = LocalBetaAppearance.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(
                if (appearance.enabled) appearance.cardPadding else Spacing.lg,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SectionTitle(text = title)
            if (helper != null) {
                SectionBody(text = helper)
            }
            content()
        }
    }
}

@Composable
private fun AboutCard(appVersion: String, modifier: Modifier = Modifier) {
    val appearance = LocalBetaAppearance.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(
                if (appearance.enabled) appearance.cardPadding else Spacing.lg,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SectionTitle(text = stringResource(R.string.settings_about))

            Text(
                text = stringResource(
                    R.string.settings_version,
                    appVersion.ifBlank { NOT_AVAILABLE },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Atribución explícita del autor, visible en Ajustes → Acerca de.
            Text(
                text = stringResource(R.string.settings_developer),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )

            SectionTitle(text = stringResource(R.string.settings_providers))
            SectionBody(text = stringResource(R.string.settings_providers_value))

            SectionTitle(text = stringResource(R.string.settings_disclaimer_title))
            SectionBody(text = stringResource(R.string.settings_disclaimer_value))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SectionBody(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

private const val NOT_AVAILABLE = "—"

/** Decimales que admite una tasa escrita a mano. */
private const val MAX_CUSTOM_RATE_DECIMALS = 4

/** Escalas que ofrece la beta; el almacén valida exactamente estas. */
private val BetaTextScales = listOf(100, 115, 130)
