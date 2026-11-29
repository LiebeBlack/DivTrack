package com.liebeblack.divtrack.core.datastore.model

import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.ProviderIds
import com.liebeblack.divtrack.core.common.utils.SourceKeys

/**
 * Preferencias del usuario tal como se persisten. Se mantienen como tipos primitivos para
 * que este módulo no dependa del dominio: el mapeo a `ThemeMode`/`RateSource` vive en `:data`
 * (misma dirección de dependencias que el resto del proyecto).
 */
data class UserPreferences(
    /** `SYSTEM` | `LIGHT` | `DARK` (nombres del enum de dominio). */
    val themeMode: String = THEME_SYSTEM,

    /** Clave canónica de la fuente por defecto: `oficial` | `paralelo`. */
    val defaultSourceKey: String = SourceKeys.OFICIAL,

    /** Sincronización periódica en segundo plano (WorkManager). */
    val autoSyncEnabled: Boolean = true,

    val syncIntervalMinutes: Int = AppConstants.SYNC_DEFAULT_INTERVAL_MINUTES,

    /** Proveedor que se consulta primero; vacío = orden automático por prioridad. */
    val preferredProviderId: String = "",

    /** El trabajo periódico solo corre con wifi (ahorra datos móviles). */
    val syncOnWifiOnly: Boolean = false,

    /** Indica si la bienvenida de primer uso ya se completó. */
    val welcomeCompleted: Boolean = false,

    /** Muestra la tasa paralela junto a la oficial en el panel. */
    val showParallelRate: Boolean = false,

    /** Activa la notificación persistente en primer plano con las tasas. */
    val enablePersistentNotification: Boolean = false,

    /** Oculta la tasa no oficial (paralelo) en la UI y en la notificación. */
    val hideUnofficialRate: Boolean = false,

    /** Valor personalizado para la tasa oficial (0 = usar valor automático). */
    val customOfficialRate: Double = 0.0,

    /** Valor personalizado para la tasa paralelo (0 = usar valor automático). */
    val customParallelRate: Double = 0.0,

    /** Interfaz beta opcional: solo presentación. */
    val betaAppearanceEnabled: Boolean = false,

    /** `COMFORTABLE` | `COMPACT`. */
    val appearanceDensity: String = APPEARANCE_COMFORTABLE,

    /** Escala adicional de texto: 100, 115 o 130. */
    val appearanceTextScalePercent: Int = 100,

    /** Fondo negro puro en modo oscuro. */
    val appearanceOledBlack: Boolean = false,

    /** Detalles secundarios visibles (proveedor, fecha, tendencia, aviso legal). */
    val appearanceShowSecondaryDetails: Boolean = true,
) {
    companion object {
        const val THEME_SYSTEM: String = "SYSTEM"
        const val THEME_LIGHT: String = "LIGHT"
        const val THEME_DARK: String = "DARK"

        const val APPEARANCE_COMFORTABLE: String = "COMFORTABLE"
        const val APPEARANCE_COMPACT: String = "COMPACT"

        /** Únicas escalas ofrecidas: más pasos convierten el ajuste en una ruleta. */
        val APPEARANCE_TEXT_SCALES: List<Int> = listOf(100, 115, 130)
    }
}
