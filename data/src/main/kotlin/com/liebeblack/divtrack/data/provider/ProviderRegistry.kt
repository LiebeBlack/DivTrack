package com.liebeblack.divtrack.data.provider

import com.liebeblack.divtrack.core.common.error.DataError
import com.liebeblack.divtrack.core.common.logging.Logger
import com.liebeblack.divtrack.core.common.time.TimeProvider
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.SourceKeys
import com.liebeblack.divtrack.core.network.error.NetworkErrorMapper
import com.liebeblack.divtrack.core.network.model.RemoteRate
import com.liebeblack.divtrack.core.network.model.RemoteRateSet
import com.liebeblack.divtrack.core.network.provider.RateProvider
import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.model.ProviderFailure
import com.liebeblack.divtrack.domain.model.ProviderStatus
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Una tasa ya resuelta junto al proveedor que la aportó.
 *
 * La procedencia viaja con la tasa porque al aplanar varios proveedores en una sola lista se
 * pierde quién publicó cada valor, y eso es justo lo que la UI muestra ("Fuente: DolarAPI").
 */
data class ResolvedRate(
    val rate: RemoteRate,
    val providerId: String,
)

/** Resultado agregado de una pasada de tasas vigentes. */
data class ProviderFetchOutcome(
    val rates: List<ResolvedRate>,
    val providerIds: List<String>,
    val failures: List<ProviderFailure>,
    val fetchedAtMillis: Long,
)

/**
 * Resultado del diagnóstico de fuentes, con las tasas que respondieron.
 *
 * [rates] existe para que el diagnóstico pueda **persistirse**: comprobar una fuente es una
 * lectura real, así que si respondió con un valor válido la app ya sabe la tasa del momento y
 * no hay razón para tirarla. Va aparte de [diagnostics] porque la pantalla de Ajustes solo
 * necesita el estado de cada fuente.
 */
data class ProviderTestOutcome(
    val diagnostics: ProviderDiagnostics,
    val rates: List<ResolvedRate>,
)

/**
 * Orquesta el multi-proveedor con tres reglas:
 *
 * 1. **La resolución es por tasa, no por proveedor**. Entre proveedores normales gana el
 *    dato MÁS FRESCO: si uno de cola publica una marca de tiempo posterior a la que ya se
 *    resolvió, la reemplaza; y si el titular ya está rancio, también lo reemplaza una
 *    fuente que respondió **en vivo sin publicar hora** (Yadio, upstream del paralelo):
 *    ver [acceptsUnstamped]. Dos excepciones, ambas de producto:
 *    - Una fuente **autoritativa** (ADR 40): el proveedor declara que es la referencia de
 *      una tasa —DolarAPI lo es del oficial, vía su endpoint dedicado— y entonces su valor
 *      no se deja pisar por nadie ni por ser más viejo; el respaldo solo se busca cuando
 *      ese proveedor **falla**. Ver [isAuthoritativeSource].
 *    - Un dato fechado en el **futuro** no compite por frescura: se degrada a lectura sin
 *      hora. Ver [withTrustedTimestamp].
 * 2. **Circuit breaker con auto-recuperación.** Un proveedor que falla queda "abierto"
 *    durante [AppConstants.PROVIDER_COOLDOWN_MILLIS]: se salta en las pasadas siguientes y
 *    nadie espera su timeout. Cumplido el periodo se reintenta solo; si responde, vuelve al
 *    servicio. Si TODOS estuvieran abiertos, se reintenta el orden completo: la app nunca se
 *    queda sin pasada por culpa del breaker.
 * 3. **El orden lo manda el usuario** (preferido primero) o la prioridad del proyecto;
 *    la pasada se corta cuando las dos tasas están resueltas **y frescas**.
 *
 * @param preferredProviderId preferencia persistida; `null` o id desconocido = automático.
 */
@Singleton
class ProviderRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards RateProvider>,
    private val errorMapper: NetworkErrorMapper,
    private val logger: Logger,
    private val timeProvider: TimeProvider,
) {

    /** Todos los proveedores registrados, ordenados por su prioridad base. */
    private val orderedProviders: List<RateProvider> = providers.sortedBy { it.priority }

    /**
     * Fuentes de referencia por proveedor (ADR 40), calculadas una sola vez.
     *
     * Antes cada tasa de cada proveedor escaneaba la lista de proveedores para saber si su
     * fuente era autoritativa: decenas de escaneos por pasada para un dato que no cambia en
     * caliente.
     */
    private val authoritativeSourcesByProvider: Map<String, Set<String>> =
        orderedProviders.associate { provider -> provider.id to provider.authoritativeSources }

    /**
     * Circuito abierto por proveedor: instante (ms) hasta el cual NO se le consulta.
     *
     * `ConcurrentHashMap` y no `HashMap`: esta tabla la escribe la pasada de sincronización
     * (dentro del mutex del repositorio) **y** el diagnóstico de Ajustes (`testAll`, fuera
     * de él, desde otro dispatcher) — el diagnóstico puede cerrar un circuito mientras una
     * pasada lo abre. Con HashMap eso es una condición de carrera real.
     */
    private val openUntilMillis = ConcurrentHashMap<String, Long>()

    suspend fun fetchLatest(preferredProviderId: String? = null): ProviderFetchOutcome =
        fetchWithOrder(availableOrder(preferredProviderId))

    /**
     * Diagnóstico: consulta TODAS las fuentes —también las de circuito abierto, porque el
     * usuario pidió expresamente saber cómo están— y devuelve el estado de cada una con la
     * marca de tiempo del dato más reciente que trajo.
     *
     * Una conexión "sana" que devuelve JSON sin pares utilizables cuenta como fallida.
     */
    suspend fun testAll(preferredProviderId: String? = null): ProviderDiagnostics =
        testAllRates(preferredProviderId).diagnostics

    /**
     * Diagnóstico completo: consulta TODAS las fuentes —también las de circuito abierto,
     * porque el usuario pidió expresamente saber cómo están— y devuelve el estado de cada una
     * con la marca de tiempo del dato más reciente que trajo, junto a las tasas que respondieron,
     * ya resueltas con la MISMA precedencia que una pasada normal: autoridad declarada por
     * fuente (ADR 40) y, si ninguna la reclama, la marca de tiempo más reciente.
     *
     * La resolución se delega a [PassAccumulator] a propósito: así "comprobar fuentes" no puede
     * dejar guardado un valor que un refresco habría descartado, ni elegir otra fuente para el
     * oficial que la que elegiría el panel.
     */
    suspend fun testAllRates(preferredProviderId: String? = null): ProviderTestOutcome =
        coroutineScope {
            val order = orderFor(preferredProviderId)
            val probes = order.map { provider -> async { provider to probe(provider) } }.awaitAll()

            // Cierra circuitos de los que respondieron bien (recuperación del breaker).
            probes.forEach { (_, probe) ->
                if (probe.status.isOk) markSuccess(probe.status.providerId)
            }

            val accumulator = PassAccumulator(timeProvider.nowMillis())
            probes.forEach { (provider, probe) ->
                probe.remoteSet?.let { remoteSet ->
                    accumulator.record(provider, kotlin.Result.success(remoteSet))
                }
            }

            ProviderTestOutcome(
                diagnostics = ProviderDiagnostics(statuses = probes.map { (_, probe) -> probe.status }),
                rates = accumulator.toOutcome().rates,
            )
        }

    /** Orden efectivo de consulta: preferido primero, resto por prioridad base. */
    private fun orderFor(preferredProviderId: String?): List<RateProvider> {
        val preferred = preferredProviderId
            ?.let { id -> orderedProviders.firstOrNull { it.id == id } }
        return if (preferred == null) {
            orderedProviders
        } else {
            listOf(preferred) + orderedProviders.filter { it !== preferred }
        }
    }

    /**
     * Orden con el breaker aplicado: los de circuito abierto se saltan, salvo que no
     * quede ninguno disponible — entonces se reintenta el orden completo antes que
     * devolver una pasada vacía.
     */
    private fun availableOrder(preferredProviderId: String?): List<RateProvider> {
        val order = orderFor(preferredProviderId)
        val now = timeProvider.nowMillis()
        val available = order.filter { provider ->
            val openUntil = openUntilMillis[provider.id] ?: return@filter true
            openUntil <= now
        }
        return available.ifEmpty { order }
    }

    private suspend fun fetchWithOrder(order: List<RateProvider>): ProviderFetchOutcome =
        coroutineScope {
            if (order.isEmpty()) {
                return@coroutineScope ProviderFetchOutcome(
                    rates = emptyList(),
                    providerIds = emptyList(),
                    failures = emptyList(),
                    fetchedAtMillis = 0L,
                )
            }

            val pass = PassAccumulator(timeProvider.nowMillis())

            // El titular va solo: si con él ya están las tasas frescas, el resto no se consulta
            // (ni se gasta radio ni se despierta a un proveedor de cola).
            pass.collect(order.first())

            if (!pass.isSatisfied()) {
                // El relevo va EN PARALELO. Secuencialmente, el tiempo total era la suma de los
                // timeouts: con `callTimeout` de 10 s y varias fuentes la pasada rozaba el
                // límite global de 15 s y descartaba tasas que ya habían llegado. Los `await`
                // se consumen en orden de prioridad, así que el merge decide exactamente igual
                // que con la cola: el paralelismo cambia cómo se pide, no cómo se resuelve.
                val pending = order.drop(1).map { provider ->
                    provider to async { fetchSafely { provider.fetchLatest() } }
                }
                for ((provider, deferred) in pending) {
                    if (pass.isSatisfied()) {
                        // Ya no hace falta nadie más: se cancela lo que siga en vuelo en vez de
                        // esperar a que caduque por su cuenta.
                        pending.forEach { (_, other) -> other.cancel() }
                        break
                    }
                    pass.record(provider, deferred.await())
                }
            }

            pass.toOutcome()
        }

    /**
     * Acumulador de una pasada: resolución por tasa, procedencia y fallos.
     *
     * Vive en una clase (y no en variables locales del bucle) porque la pasada tiene ahora dos
     * fases —titular y relevo en paralelo— y ambas escriben el mismo estado.
     */
    private inner class PassAccumulator(private val nowMillis: Long) {

        private val resolved = LinkedHashMap<String, ResolvedRate>()
        private val providerIds = mutableListOf<String>()
        private val failures = mutableListOf<ProviderFailure>()
        private var fetchedAtMillis = 0L

        /** Consulta al proveedor y acumula lo que traiga (o su fallo). Nunca lanza. */
        suspend fun collect(provider: RateProvider) {
            record(provider, fetchSafely { provider.fetchLatest() })
        }

        fun record(provider: RateProvider, outcome: kotlin.Result<RemoteRateSet>) {
            outcome
                .onSuccess { remoteSet ->
                    // Un proveedor puede responder 200 con un JSON válido y sin ninguna tasa que
                    // la app sepa usar (envoltorio de error, clave de fuente rara, valor 0).
                    // Antes eso no era éxito ni fallo: el proveedor desaparecía de la pasada
                    // sin aportar razón, y si fallaban todos la UI solo podía decir "no
                    // respondieron" (los KDoc de los cuatro proveedores prometen justo lo
                    // contrario: "el registro lo cuenta como fallo de este proveedor").
                    if (remoteSet.rates.none { rate -> rate.sourceKey in SourceKeys.all }) {
                        markFailure(provider.id)
                        failures += ProviderFailure(
                            providerId = provider.id,
                            error = DataError.Parse(
                                message = "El proveedor respondió sin tasas utilizables",
                            ),
                        )
                        logger.warn(TAG, "Proveedor ${provider.id} respondió sin tasas utilizables")
                        return@onSuccess
                    }
                    merge(provider, remoteSet)
                }
                .onFailure { throwable ->
                    markFailure(provider.id)
                    failures += ProviderFailure(
                        providerId = provider.id,
                        error = errorMapper.map(throwable),
                    )
                    logger.warn(TAG, "Proveedor ${provider.id} falló: ${throwable.message}", throwable)
                }
        }

        /** `true` cuando ya no tiene sentido gastar otro proveedor. */
        fun isSatisfied(): Boolean = !needsMoreData(resolved, nowMillis)

        fun toOutcome(): ProviderFetchOutcome = ProviderFetchOutcome(
            rates = resolved.values.toList(),
            providerIds = providerIds.toList(),
            failures = failures.toList(),
            fetchedAtMillis = fetchedAtMillis,
        )

        private fun merge(provider: RateProvider, remoteSet: RemoteRateSet) {
            fetchedAtMillis = maxOf(fetchedAtMillis, remoteSet.fetchedAtMillis)
            if (remoteSet.rates.isNotEmpty()) markSuccess(provider.id)

            var contributed = false
            remoteSet.rates.forEach { rate ->
                if (rate.sourceKey !in SourceKeys.all) return@forEach

                val candidate = rate.withTrustedTimestamp(nowMillis)
                val current = resolved[candidate.sourceKey]
                val wins = when {
                    current == null -> true
                    isAuthoritativeSource(provider.id, candidate.sourceKey) &&
                        !isAuthoritativeSource(current.providerId, candidate.sourceKey) -> true
                    isAuthoritativeSource(current.providerId, candidate.sourceKey) -> false
                    else -> isNewer(candidate.updatedAtMillis, current.rate.updatedAtMillis) ||
                        acceptsUnstamped(candidate, current, nowMillis)
                }
                if (wins) {
                    resolved[candidate.sourceKey] = ResolvedRate(
                        rate = candidate,
                        providerId = provider.id,
                    )
                    contributed = true
                }
            }
            if (contributed) providerIds += provider.id
        }
    }

    /** Sondeo de un proveedor para el diagnóstico: cómo quedó, qué trajo y de cuándo. */
    private suspend fun probe(provider: RateProvider): ProbeResult {
        return try {
            val remoteSet = provider.fetchLatest()
            val sources = remoteSet.rates
                .filter { it.sourceKey in SourceKeys.all }
                .map { it.sourceKey }
                .distinct()
            val lastUpdatedAt = remoteSet.rates.mapNotNull { it.updatedAtMillis }.maxOrNull()
            ProbeResult(
                status = ProviderStatus(
                    providerId = provider.id,
                    // "Sana" exige al menos una tasa que la app sepa usar: un 200 con un
                    // envoltorio de error o con claves raras es una caída, no un éxito (es la
                    // misma regla que aplica `PassAccumulator.record` en el refresco).
                    isOk = sources.isNotEmpty(),
                    sources = sources,
                    lastUpdatedAtMillis = lastUpdatedAt,
                    error = null,
                ),
                // Se conserva la respuesta entera (no solo las claves) para poder guardarla.
                remoteSet = remoteSet,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            logger.warn(TAG, "Diagnóstico: ${provider.id} no respondió: ${exception.message}", exception)
            ProbeResult(
                status = ProviderStatus(
                    providerId = provider.id,
                    isOk = false,
                    sources = emptyList(),
                    lastUpdatedAtMillis = null,
                    error = ProviderFailure(
                        providerId = provider.id,
                        error = errorMapper.map(exception),
                    ),
                ),
                remoteSet = null,
            )
        }
    }

    /** Estado de un sondeo y, si respondió, su respuesta para persistirla. */
    private class ProbeResult(
        val status: ProviderStatus,
        val remoteSet: RemoteRateSet?,
    )

    /**
     * `true` si todavía tiene sentido gastar otro proveedor: falta una tasa, o una de las
     * resueltas está más vieja que el umbral de frescura de su fuente. Con la marca de
     * tiempo desconocida (Yadio no publica) no se supone rancio: no se fuerza consulta.
     */
    private fun needsMoreData(resolved: Map<String, ResolvedRate>, nowMillis: Long): Boolean {
        val missing = SourceKeys.all.any { it !in resolved }
        if (missing) return true
        // Un titular autoritativo no se persigue por frescura (ADR 40): si su proveedor
        // respondió, su valor es el oficial aunque tenga días — el BCV no publica en todos
        // los días bancarios, y seguir buscando "algo más nuevo" es acabar mostrando un
        // dato ajeno con la etiqueta del oficial.
        return resolved.values.any { entry ->
            !isAuthoritativeSource(entry.providerId, entry.rate.sourceKey) && isStale(entry.rate, nowMillis)
        }
    }

    /** `true` si [providerId] es la referencia declarada de [sourceKey] (ADR 40). */
    private fun isAuthoritativeSource(providerId: String, sourceKey: String): Boolean =
        authoritativeSourcesByProvider[providerId]?.contains(sourceKey) == true

    /**
     * Igual que la regla interna, expuesta para quien persiste: al decidir si un dato nuevo
     * reemplaza al guardado hay que saber si el guardado venía de la referencia de su fuente.
     */
    fun isAuthoritative(providerId: String, sourceKey: String): Boolean =
        isAuthoritativeSource(providerId, sourceKey)

    /**
     * `true` cuando el recién llegado sirve aunque no traiga hora.
     *
     * [isNewer] exige que el candidato tenga hora, así que una fuente que responda en vivo sin
     * publicar marca de tiempo (Yadio si algún día dejara de mandar su `timestamp`, o cualquier
     * proveedor que solo publique el valor) quedaba fuera: la pasada la consultaba **justo
     * porque** el dato resuelto estaba rancio y acto seguido descartaba su respuesta, dejando
     * el cierre viejo en pantalla con una fuente sana respondiendo en vivo. Solo aplica sobre
     * un titular rancio: una lectura sin hora no puede pisar a un dato que sí está fresco.
     */
    private fun acceptsUnstamped(
        candidate: RemoteRate,
        current: ResolvedRate,
        nowMillis: Long,
    ): Boolean = candidate.updatedAtMillis == null && isStale(current.rate, nowMillis)

    /** Umbral por fuente: el oficial publica ~1 vez/día; el paralelo, por horas. */
    private fun isStale(rate: RemoteRate, nowMillis: Long): Boolean {
        val updatedAt = rate.updatedAtMillis ?: return false
        val thresholdHours = when (rate.sourceKey) {
            SourceKeys.OFICIAL -> AppConstants.STALE_RATE_HOURS
            else -> AppConstants.STALE_PARALLEL_HOURS
        }
        return nowMillis - updatedAt > thresholdHours * MILLIS_PER_HOUR
    }

    /** `true` si el candidato es estrictamente más reciente que el ya resuelto. */
    private fun isNewer(candidateMillis: Long?, currentMillis: Long?): Boolean =
        candidateMillis != null && (currentMillis == null || candidateMillis > currentMillis)

    /**
     * Baja a `null` (edad desconocida) una marca de tiempo fechada en el futuro.
     *
     * "Más adelante que el reloj" no es más reciente: es un dato roto, y la regla de
     * frescura lo habría impuesto como el más nuevo de todos (así intentó entrar el cierre
     * del 13 de octubre publicado por un CDN un domingo 11). El valor se conserva —es lo
     * mejor que hay— pero sin ventaja de su fecha y sin que la UI pinte un día inexistente.
     * La tolerancia cubre un desfase de reloj de minutos, que sí es normal.
     */
    private fun RemoteRate.withTrustedTimestamp(nowMillis: Long): RemoteRate {
        val updatedAt = updatedAtMillis ?: return this
        if (updatedAt <= nowMillis + FUTURE_TIMESTAMP_TOLERANCE_MILLIS) return this
        return copy(updatedAtMillis = null)
    }

    private fun markFailure(providerId: String) {
        openUntilMillis[providerId] = timeProvider.nowMillis() + AppConstants.PROVIDER_COOLDOWN_MILLIS
    }

    private fun markSuccess(providerId: String) {
        openUntilMillis.remove(providerId)
    }

    /**
     * Aísla el fallo de un proveedor sin romper la cancelación estructurada
     * (`CancellationException` siempre se re-lanza).
     */
    private suspend fun <T> fetchSafely(block: suspend () -> T): kotlin.Result<T> = try {
        kotlin.Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (exception: Exception) {
        kotlin.Result.failure(exception)
    }

    private companion object {
        const val TAG = "ProviderRegistry"
        const val MILLIS_PER_HOUR = 3_600_000L

        /** Un reloj desfasado minutos es normal; una tasa fechada días adelante, no. */
        const val FUTURE_TIMESTAMP_TOLERANCE_MILLIS = 2L * MILLIS_PER_HOUR
    }
}
