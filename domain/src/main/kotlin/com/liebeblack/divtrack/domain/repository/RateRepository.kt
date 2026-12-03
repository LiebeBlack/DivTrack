package com.liebeblack.divtrack.domain.repository

import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.SyncSummary
import kotlinx.coroutines.flow.Flow

/**
 * Contrato de tasas.
 *
 * Patrón Online-First con Room como única fuente de verdad para la UI:
 * - Las lecturas son `Flow` de la base local: la UI se actualiza sola cuando la red
 *   escribe y sigue funcionando sin conexión.
 * - [refreshRates] intenta la red; si responde, escribe en Room (lo que re-emite a la UI);
 *   si falla, NO toca los datos y devuelve [Result.Error] para que la UI avise.
 * - [testProviders] consulta cada fuente: es el diagnóstico de la pantalla de Ajustes y una
 *   conexión que responde JSON sin pares utilizables cuenta como fallida, no como sana.
 *   Si una fuente responde con un valor válido, ese valor se guarda con la hora de la
 *   comprobación —aunque no haya cambiado— y la UI muestra la hora nueva; la fuente que
 *   falla conserva su dato y su hora anteriores.
 */
interface RateRepository {

    fun observeRates(): Flow<List<ExchangeRate>>

    /**
     * `true` mientras la caché local venga de una reconstrucción: la base estaba dañada, se
     * recreó vacía y el usuario merece saberlo (ADR 16 y ADR 31). Vuelve a `false` cuando una
     * sincronización logra escribir tasas otra vez.
     */
    fun observeCacheRebuild(): Flow<Boolean>

    /**
     * Sincroniza contra los proveedores.
     *
     * @param force `true` cuando la pasada la pidió el usuario (refresco manual o reintento
     *   explícito): nunca se reutiliza una pasada reciente, porque la respuesta es justo lo que
     *   se pidió. En segundo plano o al abrir una pantalla puede reutilizarse la pasada que
     *   acaba de terminar, y eso es lo que evita dos rondas de red seguidas al arrancar.
     */
    suspend fun refreshRates(force: Boolean = false): Result<SyncSummary>

    suspend fun testProviders(): ProviderDiagnostics

    /**
     * Obtiene la tasa actual de una fuente específica (para el widget).
     * Retorna null si no hay datos disponibles.
     */
    suspend fun getCurrentRate(source: RateSource): ExchangeRate?

    /**
     * Observa la tasa actual de una fuente específica (para la notificación persistente).
     */
    fun observeCurrentRate(source: RateSource): Flow<ExchangeRate?>
}
