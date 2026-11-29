package com.liebeblack.divtrack.domain.model

import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.ProviderIds

/**
 * Preferencias del usuario ya interpretadas (enums, no cadenas de DataStore).
 *
 * @param defaultProviderId proveedor que se consulta primero al sincronizar. `null`
 * significa "automático": el orden por prioridad del proyecto (DolarAPI → Yadio →
 * ExchangeRateAPI). El id es la clave canónica de [ProviderIds].
 * @param syncOnWifiOnly cuando es `true`, el trabajo periódico solo corre con wifi:
 * ahorra datos móviles; cuando es `false`, corre con cualquier red disponible.
 */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultSource: RateSource = RateSource.OFICIAL,
    val autoSyncEnabled: Boolean = true,
    val syncIntervalMinutes: Int = AppConstants.SYNC_DEFAULT_INTERVAL_MINUTES,
    val defaultProviderId: String? = null,
    val syncOnWifiOnly: Boolean = false,
    val welcomeCompleted: Boolean = false,
    val showParallelRate: Boolean = false,
    val enablePersistentNotification: Boolean = false,
    val hideUnofficialRate: Boolean = false,
    val customOfficialRate: Double = 0.0,
    val customParallelRate: Double = 0.0,

    /** Interfaz beta opcional. Solo cambia la presentación; los datos y la lógica son los mismos. */
    val betaAppearanceEnabled: Boolean = false,

    val appearanceDensity: AppearanceDensity = AppearanceDensity.COMFORTABLE,

    /** 100, 115 o 130. Se aplica como escala adicional sobre la del sistema. */
    val appearanceTextScalePercent: Int = 100,

    /** Fondo negro puro en modo oscuro (pantallas OLED). */
    val appearanceOledBlack: Boolean = false,

    /** Muestra proveedor, fecha, tendencia y aviso legal en la beta. */
    val appearanceShowSecondaryDetails: Boolean = true,
)
