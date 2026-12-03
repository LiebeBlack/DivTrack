package com.liebeblack.divtrack.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Caché del widget en `SharedPreferences`, para acceso instantáneo sin Room.
 *
 * `RemoteViews` se infla en el proceso del lanzador, fuera de cualquier corrutina o scope de
 * Hilt, así que el `AppWidgetProvider` no puede consultar la base de datos: necesita un dato
 * ya masticado. Este es ese dato.
 *
 * Optimizaciones:
 * - **Escritura condicional**: `save` compara con lo que ya hay y no toca disco si nada cambió.
 *   Room puede emitir la misma tasa varias veces (preferencias, recomposición del panel,
 *   reconsulta del worker); antes cada emisión reescribía el archivo y despertaba al lanzador.
 * - Solo se guardan cuatro valores; nada de objetos ni JSON.
 * - Singleton thread-safe para uso desde `AppWidgetProvider` (sin Hilt).
 */
class WidgetDataManager private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Lectura síncrona desde memoria (SharedPreferences cachea el archivo en el proceso). */
    fun read(): WidgetRateData {
        // Se guarda como texto, no como `Float`: un flotante de 32 bits convierte 954,55 en
        // 954,549987…, así que el widget y el panel podrían diferir en cuanto se mostrara más
        // de dos decimales. La clave `float` se conserva como respaldo para las instalaciones
        // que todavía no han actualizado el widget.
        val official = prefs.getString(KEY_OFFICIAL_TEXT, null)?.toDoubleOrNull()
            ?: prefs.getFloat(KEY_LEGACY_RATE, 0f).toDouble()
        val parallel = prefs.getString(KEY_PARALLEL_TEXT, null)?.toDoubleOrNull()

        return WidgetRateData(
            officialRate = official,
            parallelRate = parallel,
            timestamp = prefs.getLong(KEY_TIMESTAMP, 0L),
            source = prefs.getString(KEY_SOURCE, null) ?: UNKNOWN_SOURCE,
        )
    }

    /**
     * Guarda el estado del widget. Devuelve `true` si hubo algo que escribir.
     *
     * `parallelRate = null` significa «no se muestra el paralelo» (preferencia apagada o dato
     * ausente) y borra el valor guardado, para que un widget detallado no siga enseñando una
     * tasa que el panel ya oculta.
     */
    fun save(
        officialRate: Double,
        parallelRate: Double?,
        timestamp: Long,
        source: String,
    ): Boolean {
        val current = read()
        if (current.officialRate == officialRate &&
            current.parallelRate == parallelRate &&
            current.timestamp == timestamp &&
            current.source == source
        ) {
            return false
        }

        prefs.edit {
            putString(KEY_OFFICIAL_TEXT, officialRate.toString())
            if (parallelRate != null) {
                putString(KEY_PARALLEL_TEXT, parallelRate.toString())
            } else {
                remove(KEY_PARALLEL_TEXT)
            }
            putLong(KEY_TIMESTAMP, timestamp)
            putString(KEY_SOURCE, source)
        }
        return true
    }

    /** Limpia la caché (útil para errores o datos obsoletos). */
    fun clearCache() {
        prefs.edit {
            remove(KEY_LEGACY_RATE)
            remove(KEY_OFFICIAL_TEXT)
            remove(KEY_PARALLEL_TEXT)
            remove(KEY_TIMESTAMP)
            remove(KEY_SOURCE)
        }
    }

    companion object {
        private const val PREFS_NAME = "rate_widget_prefs"
        private const val UNKNOWN_SOURCE = "unknown"

        /** Clave heredada (`Float`): solo se lee como respaldo, ya no se escribe. */
        private const val KEY_LEGACY_RATE = "rate"
        private const val KEY_OFFICIAL_TEXT = "rate_text"
        private const val KEY_PARALLEL_TEXT = "parallel_text"
        private const val KEY_TIMESTAMP = "timestamp"
        private const val KEY_SOURCE = "source"

        @Volatile
        private var instance: WidgetDataManager? = null

        /**
         * Instancia única. Guarda el `applicationContext`, no el contexto recibido: un widget
         * puede quedarse en memoria durante horas y retener una Activity sería una fuga.
         */
        fun getInstance(context: Context): WidgetDataManager =
            instance ?: synchronized(this) {
                instance ?: WidgetDataManager(context.applicationContext).also { instance = it }
            }
    }
}

/** Estado mínimo que necesitan los tres widgets. */
data class WidgetRateData(
    val officialRate: Double,
    val parallelRate: Double?,
    val timestamp: Long,
    val source: String,
) {
    val hasOfficial: Boolean get() = officialRate > 0.0
    val hasCheckedAt: Boolean get() = timestamp > 0L
}
