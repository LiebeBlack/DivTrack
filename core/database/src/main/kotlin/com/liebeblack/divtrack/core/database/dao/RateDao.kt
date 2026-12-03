package com.liebeblack.divtrack.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.liebeblack.divtrack.core.database.entity.CurrentRateEntity
import com.liebeblack.divtrack.core.database.entity.RateHistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a datos de tasas. Las lecturas son `Flow`: Room re-emite al escribir, y esa es
 * la pieza que hace que la UI se actualice sola (online y offline) sin polling.
 */
@Dao
interface RateDao {

    @Query("SELECT * FROM ${CurrentRateEntity.TABLE_NAME}")
    fun observeCurrentRates(): Flow<List<CurrentRateEntity>>

    /** Observa una sola tasa por fuente (para notificación persistente). */
    @Query("SELECT * FROM ${CurrentRateEntity.TABLE_NAME} WHERE source = :source LIMIT 1")
    fun observeCurrentRate(source: String): Flow<CurrentRateEntity?>

    /** Valor vigente puntual: se usa como "cierre anterior" en la primera sincronización. */
    @Query("SELECT * FROM ${CurrentRateEntity.TABLE_NAME} WHERE source = :source LIMIT 1")
    suspend fun currentRate(source: String): CurrentRateEntity?

    @Upsert
    suspend fun upsertCurrentRates(rates: List<CurrentRateEntity>)

    /**
     * Todos los cierres anteriores a [epochDay], uno por fuente (el más reciente de cada una).
     *
     * Una consulta en lugar de una por fuente: la sincronización necesita la tendencia de todas
     * las tasas a la vez, y antes eran hasta cuatro `SELECT` pequeños por pasada. La
     * subconsulta correlacionada resuelve por la clave primaria `(source, epoch_day)`.
     */
    @Query(
        "SELECT * FROM ${RateHistoryEntity.TABLE_NAME} WHERE epoch_day = (" +
            "SELECT MAX(previo.epoch_day) FROM ${RateHistoryEntity.TABLE_NAME} AS previo " +
            "WHERE previo.source = ${RateHistoryEntity.TABLE_NAME}.source " +
            "AND previo.epoch_day < :epochDay)",
    )
    suspend fun previousCloses(epochDay: Long): List<RateHistoryEntity>

    /** Todas las tasas vigentes: respaldo del cierre anterior en una sola lectura. */
    @Query("SELECT * FROM ${CurrentRateEntity.TABLE_NAME}")
    suspend fun currentRates(): List<CurrentRateEntity>

    /**
     * Escribe (o corrige) el cierre del día en curso. Idempotente por `(source, epoch_day)`.
     *
     * No hay consulta de lectura de la serie: la pantalla que la usaba ya no existe, así que
     * este DAO no expone ningún `Flow` de cierres.
     */
    @Upsert
    suspend fun upsertDailyCloses(closes: List<RateHistoryEntity>)

    @Query("DELETE FROM ${RateHistoryEntity.TABLE_NAME} WHERE epoch_day < :beforeEpochDay")
    suspend fun pruneDailyCloses(beforeEpochDay: Long): Int

    /**
     * Commit atómico de una sincronización: tasa vigente + cierre diario en UNA transacción.
     *
     * Por qué existe: escribir en dos operaciones separadas deja una ventana donde un kill
     * del proceso produce tasas actuales nuevas con cierres diarios viejos — y la flecha de
     * tendencia (que compara contra el cierre) sale corrupta hasta el día siguiente.
     * Dentro de `@Transaction` o se aplica todo o no se aplica nada.
     */
    @Transaction
    suspend fun commitRateSync(
        rates: List<CurrentRateEntity>,
        closes: List<RateHistoryEntity>,
    ) {
        upsertCurrentRates(rates)
        upsertDailyCloses(closes)
    }
}
