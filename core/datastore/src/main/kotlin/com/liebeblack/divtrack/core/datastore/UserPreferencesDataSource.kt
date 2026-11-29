package com.liebeblack.divtrack.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.ProviderIds
import com.liebeblack.divtrack.core.common.utils.SourceKeys
import com.liebeblack.divtrack.core.datastore.model.UserPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Contrato de preferencias. Es una interfaz para poder testear el repositorio en JVM pura
 * (la implementación real depende de DataStore/Android).
 */
interface UserPreferencesDataSource {

    val preferences: Flow<UserPreferences>

    suspend fun setThemeMode(themeMode: String)

    suspend fun setDefaultSource(sourceKey: String)

    suspend fun setAutoSyncEnabled(enabled: Boolean)

    suspend fun setSyncIntervalMinutes(minutes: Int)

    /** Vacío = orden automático por prioridad del proyecto. */
    suspend fun setPreferredProvider(providerId: String)

    suspend fun setSyncOnWifiOnly(enabled: Boolean)

    suspend fun setWelcomeCompleted(completed: Boolean)

    suspend fun setShowParallelRate(enabled: Boolean)

    suspend fun setEnablePersistentNotification(enabled: Boolean)

    suspend fun setHideUnofficialRate(enabled: Boolean)

    suspend fun setCustomOfficialRate(rate: Double)

    suspend fun setCustomParallelRate(rate: Double)

    suspend fun setBetaAppearanceEnabled(enabled: Boolean)

    suspend fun setAppearanceDensity(density: String)

    suspend fun setAppearanceTextScalePercent(percent: Int)

    suspend fun setAppearanceOledBlack(enabled: Boolean)

    suspend fun setAppearanceShowSecondaryDetails(enabled: Boolean)
}

@Singleton
class DataStoreUserPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesDataSource {

    override val preferences: Flow<UserPreferences> = dataStore.data
        // Un archivo corrupto o ilegible no debe tumbar la app: se parte de valores vacíos
        // (los defaults del modelo) y se reescribe en el siguiente cambio del usuario.
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences -> preferences.toUserPreferences() }

    override suspend fun setThemeMode(themeMode: String) {
        dataStore.edit { it[Keys.THEME_MODE] = normaliseThemeMode(themeMode) }
    }

    override suspend fun setDefaultSource(sourceKey: String) {
        val normalised = sourceKey.lowercase().takeIf { it in SourceKeys.all } ?: SourceKeys.OFICIAL
        dataStore.edit { it[Keys.DEFAULT_SOURCE] = normalised }
    }

    override suspend fun setAutoSyncEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SYNC] = enabled }
    }

    override suspend fun setSyncIntervalMinutes(minutes: Int) {
        dataStore.edit {
            it[Keys.SYNC_INTERVAL] = minutes.coerceAtLeast(AppConstants.SYNC_MIN_INTERVAL_MINUTES)
        }
    }

    override suspend fun setPreferredProvider(providerId: String) {
        val normalised = providerId.trim().takeIf { it in ProviderIds.ordered }.orEmpty()
        dataStore.edit { it[Keys.PREFERRED_PROVIDER] = normalised }
    }

    override suspend fun setSyncOnWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.SYNC_ON_WIFI_ONLY] = enabled }
    }

    override suspend fun setWelcomeCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.WELCOME_COMPLETED] = completed }
    }

    override suspend fun setShowParallelRate(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_PARALLEL_RATE] = enabled }
    }

    override suspend fun setEnablePersistentNotification(enabled: Boolean) {
        dataStore.edit { it[Keys.ENABLE_PERSISTENT_NOTIFICATION] = enabled }
    }

    override suspend fun setHideUnofficialRate(enabled: Boolean) {
        dataStore.edit { it[Keys.HIDE_UNOFFICIAL_RATE] = enabled }
    }

    override suspend fun setCustomOfficialRate(rate: Double) {
        dataStore.edit { it[Keys.CUSTOM_OFFICIAL_RATE] = rate.sanitisedCustomRate() }
    }

    override suspend fun setCustomParallelRate(rate: Double) {
        dataStore.edit { it[Keys.CUSTOM_PARALLEL_RATE] = rate.sanitisedCustomRate() }
    }

    /**
     * Una tasa manual solo es válida si es un número positivo y finito; cualquier otra cosa
     * (vacío, texto, `NaN`, infinito o negativo) significa "sin tasa manual" y se guarda como
     * 0. Así el repositorio nunca tiene que defenderse de un valor imposible.
     */
    private fun Double.sanitisedCustomRate(): Double = takeIf { it.isFinite() && it > 0.0 } ?: 0.0

    override suspend fun setBetaAppearanceEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BETA_APPEARANCE_ENABLED] = enabled }
    }

    override suspend fun setAppearanceDensity(density: String) {
        val normalised = density.takeIf { it == UserPreferences.APPEARANCE_COMPACT }
            ?: UserPreferences.APPEARANCE_COMFORTABLE
        dataStore.edit { it[Keys.APPEARANCE_DENSITY] = normalised }
    }

    override suspend fun setAppearanceTextScalePercent(percent: Int) {
        val normalised = percent.takeIf { it in UserPreferences.APPEARANCE_TEXT_SCALES } ?: 100
        dataStore.edit { it[Keys.APPEARANCE_TEXT_SCALE] = normalised }
    }

    override suspend fun setAppearanceOledBlack(enabled: Boolean) {
        dataStore.edit { it[Keys.APPEARANCE_OLED_BLACK] = enabled }
    }

    override suspend fun setAppearanceShowSecondaryDetails(enabled: Boolean) {
        dataStore.edit { it[Keys.APPEARANCE_SHOW_SECONDARY_DETAILS] = enabled }
    }

    private fun normaliseThemeMode(value: String): String = when (value.uppercase()) {
        UserPreferences.THEME_LIGHT -> UserPreferences.THEME_LIGHT
        UserPreferences.THEME_DARK -> UserPreferences.THEME_DARK
        else -> UserPreferences.THEME_SYSTEM
    }

    private fun Preferences.toUserPreferences(): UserPreferences = UserPreferences(
        themeMode = this[Keys.THEME_MODE] ?: UserPreferences.THEME_SYSTEM,
        defaultSourceKey = this[Keys.DEFAULT_SOURCE] ?: SourceKeys.OFICIAL,
        autoSyncEnabled = this[Keys.AUTO_SYNC] ?: true,
        syncIntervalMinutes = this[Keys.SYNC_INTERVAL]
            ?: AppConstants.SYNC_DEFAULT_INTERVAL_MINUTES,
        preferredProviderId = this[Keys.PREFERRED_PROVIDER].orEmpty(),
        syncOnWifiOnly = this[Keys.SYNC_ON_WIFI_ONLY] ?: false,
        welcomeCompleted = this[Keys.WELCOME_COMPLETED] ?: false,
        showParallelRate = this[Keys.SHOW_PARALLEL_RATE] ?: false,
        enablePersistentNotification = this[Keys.ENABLE_PERSISTENT_NOTIFICATION] ?: false,
        hideUnofficialRate = this[Keys.HIDE_UNOFFICIAL_RATE] ?: false,
        customOfficialRate = this[Keys.CUSTOM_OFFICIAL_RATE] ?: 0.0,
        customParallelRate = this[Keys.CUSTOM_PARALLEL_RATE] ?: 0.0,
        betaAppearanceEnabled = this[Keys.BETA_APPEARANCE_ENABLED] ?: false,
        appearanceDensity = this[Keys.APPEARANCE_DENSITY]
            ?: UserPreferences.APPEARANCE_COMFORTABLE,
        appearanceTextScalePercent = this[Keys.APPEARANCE_TEXT_SCALE] ?: 100,
        appearanceOledBlack = this[Keys.APPEARANCE_OLED_BLACK] ?: false,
        appearanceShowSecondaryDetails = this[Keys.APPEARANCE_SHOW_SECONDARY_DETAILS] ?: true,
    )

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_SOURCE = stringPreferencesKey("default_source")
        val AUTO_SYNC = booleanPreferencesKey("auto_sync_enabled")
        val SYNC_INTERVAL = intPreferencesKey("sync_interval_minutes")
        val PREFERRED_PROVIDER = stringPreferencesKey("preferred_provider_id")
        val SYNC_ON_WIFI_ONLY = booleanPreferencesKey("sync_on_wifi_only")
        val WELCOME_COMPLETED = booleanPreferencesKey("welcome_completed")
        val SHOW_PARALLEL_RATE = booleanPreferencesKey("show_parallel_rate")
        val ENABLE_PERSISTENT_NOTIFICATION = booleanPreferencesKey("enable_persistent_notification")
        val HIDE_UNOFFICIAL_RATE = booleanPreferencesKey("hide_unofficial_rate")
        val CUSTOM_OFFICIAL_RATE = doublePreferencesKey("custom_official_rate")
        val CUSTOM_PARALLEL_RATE = doublePreferencesKey("custom_parallel_rate")
        val BETA_APPEARANCE_ENABLED = booleanPreferencesKey("beta_appearance_enabled")
        val APPEARANCE_DENSITY = stringPreferencesKey("appearance_density")
        val APPEARANCE_TEXT_SCALE = intPreferencesKey("appearance_text_scale_percent")
        val APPEARANCE_OLED_BLACK = booleanPreferencesKey("appearance_oled_black")
        val APPEARANCE_SHOW_SECONDARY_DETAILS =
            booleanPreferencesKey("appearance_show_secondary_details")
    }
}
