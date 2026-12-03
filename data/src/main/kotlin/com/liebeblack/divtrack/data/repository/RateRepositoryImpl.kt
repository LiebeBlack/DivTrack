package com.liebeblack.divtrack.data.repository

import android.database.sqlite.SQLiteException
import com.liebeblack.divtrack.core.common.error.DataError
import com.liebeblack.divtrack.core.common.logging.Logger
import com.liebeblack.divtrack.core.common.result.Result
import com.liebeblack.divtrack.core.common.time.TimeProvider
import com.liebeblack.divtrack.core.common.utils.AppConstants
import com.liebeblack.divtrack.core.common.utils.ProviderIds
import com.liebeblack.divtrack.core.database.DatabaseRebuildTracker
import com.liebeblack.divtrack.core.database.datasource.RateLocalDataSource
import com.liebeblack.divtrack.core.database.entity.CurrentRateEntity
import com.liebeblack.divtrack.core.database.entity.RateHistoryEntity
import com.liebeblack.divtrack.core.datastore.UserPreferencesDataSource
import com.liebeblack.divtrack.core.datastore.model.UserPreferences
import com.liebeblack.divtrack.core.network.monitor.ConnectivityObserver
import com.liebeblack.divtrack.data.di.IoDispatcher
import com.liebeblack.divtrack.data.mapper.toDailyCloseEntity
import com.liebeblack.divtrack.data.mapper.toDomain
import com.liebeblack.divtrack.data.mapper.toEntity
import com.liebeblack.divtrack.data.provider.ProviderRegistry
import com.liebeblack.divtrack.data.provider.ResolvedRate
import com.liebeblack.divtrack.domain.model.ExchangeRate
import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.model.ProviderFailure
import com.liebeblack.divtrack.domain.model.ProviderStatus
import com.liebeblack.divtrack.domain.model.RateSource
import com.liebeblack.divtrack.domain.model.SyncSummary
import com.liebeblack.divtrack.domain.repository.RateRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Implementación Online-First.
 *
 * Reglas que se cumplen aquí (y que son el corazón del proyecto):
 *
 * 1. **Room es la única fuente de verdad para la UI.** Todas las lecturas son `Flow` de
 *    Room: la pantalla se actualiza sola cuando la red escribe y sigue funcionando offline.
 * 2. **Un fallo de red no toca los datos.** Si los proveedores fallan, no se escribe nada
 *    y se devuelve [Result.Error]; la UI muestra el aviso con lo que ya tenía.
 * 3. **Single-flight.** Un [Mutex] evita que el refresco manual, el arranque y WorkManager
 *    disparen tres sincronizaciones simultáneas.
 * 4. **El cierre de cada día se persiste.** Cada sync escribe la fila de hoy en el cierre
 *    diario, de modo que mañana existe un "cierre anterior" real para la flecha de tendencia
 *    incluso si la app estuvo cerrada.
 * 5. **La última lectura vive en memoria.** Si Room falla en caliente (archivo dañado, disco
 *    lleno, base en reconstrucción), el flujo no mata al colector: reintenta un par de veces
 *    y, si no hay arreglo, sirve la última lista leída en esta sesión. Es el respaldo que
 *    mantiene a la calculadora calculando aunque la caché desaparezca (ADR 31).
 * 6. **Un fallo de escritura no tumba la pantalla.** Si Room rechaza el commit, el error sube
 *    clasificado como [DataError.Storage] y la UI lo cuenta; el usuario se queda con las
 *    tasas viejas en pantalla en vez de perder la app por una excepción sin dueño.
 * 7. **Ninguna excepción cruza esta frontera.** Lo que no esté clasificado (una base cerrada a
 *    mitad, un `IllegalStateException` de Room, un archivo de preferencias ilegible) también
 *    sale como [Result.Error] tipado: arriba solo hay ViewModels, y una excepción sin dueño
 *    ahí sí se convierte en una caída de la app.
 * 8. **Una comprobación con éxito mueve la hora de comprobación, aunque el valor no cambie.**
 *    Si los proveedores responden con datos válidos, todas las fuentes devueltas se escriben con
 *    `fetchedAtMillis = ahora`, incluso cuando el número es idéntico al guardado: lo que cambió
 *    es que se comprobó, y eso la UI lo muestra ("Comprobada …"). Vale igual para el refresco y
 *    para el botón de diagnóstico de Ajustes; lo que NUNCA se reescribe es la fecha de
 *    publicación del proveedor (`updatedAtMillis`), que no la decide la app.
 */
@Singleton
class RateRepositoryImpl @Inject constructor(
    private val providerRegistry: ProviderRegistry,
    private val localDataSource: RateLocalDataSource,
    private val databaseRebuildTracker: DatabaseRebuildTracker,
    private val preferencesDataSource: UserPreferencesDataSource,
    private val timeProvider: TimeProvider,
    private val logger: Logger,
    private val connectivityObserver: ConnectivityObserver,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : RateRepository {

    private val syncMutex = Mutex()

    /**
     * Última pasada exitosa de este proceso y cuándo terminó.
     *
     * Sirve para que abrir una segunda pantalla justo después no repita la sincronización
     * entera: el mutex serializa las pasadas, pero no comparte su resultado, así que el segundo
     * llamador pagaba otra ronda completa de red.
     */
    private var lastSuccess: SyncSummary? = null
    private var lastSuccessAtMillis: Long = 0L

    /**
     * Última lista de tasas servida a la UI en este proceso. Se actualiza con cada emisión
     * de Room que traiga contenido, **no** se borra si la base se reconstruye vacía (la
     * memoria es el único sitio donde quedan esas tasas) y se sirve cuando la lectura falla
     * del todo.
     */
    private val lastKnownRates = MutableStateFlow<List<ExchangeRate>>(emptyList())

    /**
     * Tasas guardadas, ya con las tasas manuales de Ajustes aplicadas.
     *
     * La fusión vive aquí, y no en cada pantalla, porque el panel, la calculadora, la
     * notificación persistente y el widget leen tasas por caminos distintos: si cada uno
     * aplicara su propia regla, el mismo valor podría verse distinto en cada sitio.
     */
    override fun observeRates(): Flow<List<ExchangeRate>> =
        combine(
            cachedRates(),
            customRatePreferences(),
        ) { rates, preferences -> rates.applyCustomRates(preferences) }
            .flowOn(ioDispatcher)

    /**
     * Preferencias para el flujo de tasas, a prueba de archivo ilegible: si no se pueden leer,
     * se emiten los valores por defecto (ninguna tasa manual) en vez de matar el colector del
     * panel. El respaldo correcto es seguir mostrando las tasas guardadas, no quedarse mudo.
     */
    private fun customRatePreferences(): Flow<UserPreferences> =
        preferencesDataSource.preferences
            // Al flujo de tasas solo le importan las dos tasas manuales: sin esta proyección,
            // cambiar el tema o la densidad re-emitía el `UserPreferences` completo y
            // reconstruía la lista entera en el panel, la calculadora, el widget y la
            // notificación a la vez, sin que hubiera cambiado ninguna tasa.
            .map { preferences -> preferences.withCustomRatesOnly() }
            .distinctUntilChanged()
            .catch { throwable ->
                if (throwable is CancellationException) throw throwable
                logger.warn(TAG, "Preferencias ilegibles: se usan las tasas automáticas", throwable)
                emit(UserPreferences())
            }

    /** Proyección con lo único que le importa al flujo de tasas: las tasas manuales. */
    private fun UserPreferences.withCustomRatesOnly(): UserPreferences = UserPreferences(
        customOfficialRate = customOfficialRate,
        customParallelRate = customParallelRate,
    )

    private fun cachedRates(): Flow<List<ExchangeRate>> =
        localDataSource.observeCurrentRates()
            .map { entities ->
                entities
                    .map { entity -> entity.toDomain() }
                    .sortedBy { rate -> rate.source.displayOrder }
            }
            .onEach { rates ->
                // Una emisión vacía no borra la memoria: si Room se reconstruyó, la última
                // lectura real es lo único que queda para que el cálculo siga funcionando.
                if (rates.isNotEmpty()) lastKnownRates.value = rates
            }
            .retryWhen { cause, attempt ->
                val retriable = cause is SQLiteException && attempt < RATE_FLOW_RETRY_ATTEMPTS
                if (retriable) delay(RATE_FLOW_RETRY_DELAY_MILLIS)
                retriable
            }
            // Si la lectura se cae del todo, se sirve la última lectura real de la sesión:
            // este respaldo salva la pantalla cuando Room no puede leerse (base dañada,
            // disco lleno, reconstrucción en curso). El map de abajo se encarga de sustituir
            // emisiones vacías por ese mismo respaldo.
            .catch { throwable ->
                logger.warn(
                    TAG,
                    "La lectura de tasas falló: se sirve la última lectura en memoria",
                    throwable,
                )
                emit(lastKnownRates.value)
            }
            .map { rates -> rates.ifEmpty { lastKnownRates.value } }

    override fun observeCacheRebuild(): Flow<Boolean> = databaseRebuildTracker.rebuilt

    override suspend fun refreshRates(force: Boolean): Result<SyncSummary> = withContext(ioDispatcher) {
        try {
            syncMutex.withLock { performRatesRefresh(force) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            // La cancelación estructurada se propaga; cualquier otro fallo se clasifica aquí
            // porque el contrato de la capa de datos es devolver `Result`, nunca lanzar.
            logger.error(TAG, "La sincronización falló de forma no clasificada", exception)
            Result.Error(DataError.Unknown(cause = exception))
        }
    }

    /**
     * Comprobación de fuentes para Ajustes: lee la red con todos los proveedores y, si
     * alguno responde, guarda su lectura (nunca una más vieja que la ya guardada; ver
     * [keepNewest]). Respeta el proveedor preferido del usuario.
     */
    override suspend fun testProviders(): ProviderDiagnostics = withContext(ioDispatcher) {
        try {
            val outcome = providerRegistry.testAllRates(preferredProviderId())
            persistCheckedRates(outcome.rates)
            outcome.diagnostics
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            // El diagnóstico alimenta una pantalla, así que no puede lanzar: se devuelve el
            // estado más honesto posible (ninguna fuente comprobada, todas marcadas como
            // caídas con la causa real) en lugar de dejar la corrutina de Ajustes muerta.
            logger.error(TAG, "El diagnóstico de fuentes falló de forma no clasificada", exception)
            ProviderDiagnostics(
                statuses = ProviderIds.ordered.map { providerId ->
                    ProviderStatus(
                        providerId = providerId,
                        isOk = false,
                        sources = emptyList(),
                        error = ProviderFailure(
                            providerId = providerId,
                            error = DataError.Unknown(cause = exception),
                        ),
                    )
                },
            )
        }
    }

    /**
     * Guarda lo que el diagnóstico acertó, con la hora de **esta** comprobación.
     *
     * Una fuente que responde con un valor válido es una lectura real: no hay razón para
     * descartarla solo porque la pidió el botón de Ajustes. La escritura pasa por
     * `commitRateSync` (misma transacción que un refresco) y la precedencia ya la resolvió
     * `ProviderRegistry.testAllRates`, así que aquí solo se traduce a entidades.
     *
     * Reglas que se respetan a propósito:
     * - Solo se escriben las fuentes que respondieron. La que falló conserva su valor y su
     *   `fetchedAt` viejo: no se comprobó, y decir "comprobada hace un minuto" sería mentira.
     * - Se escribe aunque el valor sea idéntico al guardado, porque lo que hay que mover es la
     *   hora de la comprobación, no el número.
     * - Un fallo de escritura no rompe el diagnóstico: la pantalla de Ajustes tiene que poder
     *   informar de salud de red aunque Room esté caído.
     */
    private suspend fun persistCheckedRates(rates: List<ResolvedRate>) {
        if (rates.isEmpty()) return

        val epochDay = timeProvider.today().toEpochDay()
        val checkedAtMillis = timeProvider.nowMillis()
        val trend = readTrendContext(epochDay)
                    val entities = rates.mapNotNull { resolved ->
            val source = RateSource.fromKey(resolved.rate.sourceKey) ?: return@mapNotNull null
            keepNewest(
                candidate = resolved.rate.toEntity(
                    providerId = resolved.providerId,
                    previousClose = trend.previousCloseFor(source, resolved.rate.value),
                    fetchedAtMillis = checkedAtMillis,
                ),
                stored = trend.stored[resolved.rate.sourceKey],
            )
        }
        if (entities.isEmpty()) return

        try {
            localDataSource.commitRateSync(
                rates = entities,
                closes = entities.map { entity -> entity.toDailyCloseEntity(epochDay) },
            )
            // Hay datos nuevos en Room: el aviso de reconstrucción deja de ser cierto también
            // cuando la primera escritura llega por el diagnóstico (caché vacía, sin sync).
            databaseRebuildTracker.markRecovered()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            logger.warn(TAG, "El diagnóstico no pudo guardar las tasas comprobadas", exception)
        }
    }

    /**
     * Obtiene la tasa actual de una fuente específica (para el widget).
     * Lectura síncrona de Room: ultra-rápida, sin bloqueos de UI.
     */
    override suspend fun getCurrentRate(source: RateSource): ExchangeRate? = withContext(ioDispatcher) {
        try {
            val stored = localDataSource.currentRate(source.key)?.toDomain()
            val preferences = readPreferencesOrNull()
            val custom = preferences?.customRateFor(source)
            if (custom == null) {
                stored
            } else {
                // Se conserva la edad de la comprobación guardada: el refresco al volver a la
                // pantalla y el widget siguen sabiendo cuándo se miró la red por última vez.
                customRate(source, custom, stored?.fetchedAtMillis ?: timeProvider.nowMillis())
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            logger.warn(TAG, "No se pudo leer la tasa actual de ${source.key}", exception)
            null
        }
    }

    /**
     * Observa la tasa actual de una fuente específica (para la notificación persistente).
     * Flow ligero que solo emite cuando cambia esa tasa específica.
     */
    override fun observeCurrentRate(source: RateSource): Flow<ExchangeRate?> =
        combine(
            localDataSource.observeCurrentRate(source.key).map { entity -> entity?.toDomain() },
            customRatePreferences(),
        ) { stored, preferences ->
            preferences.customRateFor(source)?.let { custom ->
                customRate(source, custom, stored?.fetchedAtMillis ?: timeProvider.nowMillis())
            } ?: stored
        }
            .flowOn(ioDispatcher)

    /**
     * Preferencias para una lectura puntual. Si el archivo no se puede leer, se sigue con el
     * dato guardado en lugar de devolver `null`: una preferencia ilegible no puede dejar el
     * widget sin tasa.
     */
    private suspend fun readPreferencesOrNull(): UserPreferences? = try {
        preferencesDataSource.preferences.first()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (exception: Exception) {
        logger.warn(TAG, "Preferencias ilegibles: se usa la tasa guardada", exception)
        null
    }

    /**
     * Tasa manual de una fuente, o `null` si el usuario no fijó ninguna.
     *
     * Semántica deliberada: una tasa manual **reemplaza el valor** y deja la tendencia plana
     * (`previousClose = null`), porque un número escrito a mano no tiene cierre anterior de
     * mercado con el que compararse. Sin marca de tiempo del proveedor (`updatedAtMillis =
     * null`) para no fechar como "publicado" algo que publicó el usuario, y conservando
     * `fetchedAtMillis` del dato guardado para que la regla de refresco siga funcionando.
     */
    private fun customRate(source: RateSource, value: Double, fetchedAtMillis: Long): ExchangeRate =
        ExchangeRate(
            source = source,
            value = value,
            previousClose = null,
            providerId = ProviderIds.CUSTOM,
            updatedAtMillis = null,
            fetchedAtMillis = fetchedAtMillis,
        )

    private fun List<ExchangeRate>.applyCustomRates(preferences: UserPreferences): List<ExchangeRate> {
        val customSources = RateSource.entries.mapNotNull { source ->
            preferences.customRateFor(source)?.let { value -> source to value }
        }
        if (customSources.isEmpty()) return this

        val nowMillis = timeProvider.nowMillis()
        val bySource = associateBy { rate -> rate.source }.toMutableMap()
        customSources.forEach { (source, value) ->
            val stored = bySource[source]
            bySource[source] = customRate(source, value, stored?.fetchedAtMillis ?: nowMillis)
        }
        return bySource.values.sortedBy { rate -> rate.source.displayOrder }
    }

    private fun UserPreferences.customRateFor(source: RateSource): Double? = when (source) {
        RateSource.OFICIAL -> customOfficialRate
        RateSource.PARALELO -> customParallelRate
    }.takeIf { rate -> rate.isFinite() && rate > 0.0 }

    /**
     * Preferencia persistida, normalizada: `null` = orden automático.
     *
     * Una preferencia ilegible degrada al orden automático en lugar de tumbar la pasada: es
     * una comodidad del usuario, no un requisito para traer el dólar del día. Sin esto, un
     * archivo de preferencias dañado dejaba al panel sin sincronizar y al comprobador de
     * fuentes sin poder ni responder.
     */
    private suspend fun preferredProviderId(): String? = try {
        preferencesDataSource.preferences.first().preferredProviderId
            .takeIf { it.isNotBlank() }
            ?.takeIf { it in ProviderIds.ordered }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (exception: Exception) {
        logger.warn(TAG, "Preferencia de proveedor ilegible: se usa el orden automático", exception)
        null
    }

    private suspend fun performRatesRefresh(force: Boolean): Result<SyncSummary> =
        withTimeoutOrNull(SYNC_TOTAL_TIMEOUT_MILLIS) {
            // Fallo rápido: sin conectividad no se espera al timeout para decir "sin conexión".
            // El usuario ve el aviso al instante y se ahorra el trabajo de red. Es una pista,
            // no un requisito: `ConnectivityObserver` solo responde "false" cuando de verdad no
            // hay ninguna red activa, así que un falso negativo no puede dejar la app muda.
            if (!connectivityObserver.isOnline()) {
                logger.warn(TAG, "Sincronización omitida: el sistema no reporta ninguna red activa")
                return@withTimeoutOrNull Result.Error(DataError.Network(message = "Sin conexión a internet"))
            }

            // Puerta de frescura: abrir la calculadora justo después de que el panel
            // sincronizara lanzaba una SEGUNDA pasada completa. Dentro de la ventana se
            // devuelve la pasada recién terminada sin tocar la red; un refresco pedido por el
            // usuario (`force`) nunca se salta, porque su respuesta es lo que se pidió.
            val recent = lastSuccess
            if (!force &&
                recent != null &&
                timeProvider.nowMillis() - lastSuccessAtMillis < SYNC_COALESCE_WINDOW_MILLIS
            ) {
                return@withTimeoutOrNull Result.Success(recent)
            }
            // A partir de aquí la pasada es real: si falla, la siguiente no debe reutilizar el
            // éxito anterior y tiene que volver a intentarlo.
            lastSuccess = null

            val outcome = providerRegistry.fetchLatest(preferredProviderId())

            if (outcome.rates.isEmpty()) {
                val error = mostInformativeFailure(outcome.failures)
                logger.warn(TAG, "Sincronización sin datos: ${error.message ?: error::class.simpleName}")
                return@withTimeoutOrNull Result.Error(error)
            }

            val epochDay = timeProvider.today().toEpochDay()

            // Una lectura para toda la tendencia: antes cada tasa hacía su propia consulta de
            // cierre anterior (y otra de respaldo), así que una pasada abría hasta cuatro
            // `SELECT` pequeños. Ahora son dos, sin importar cuántas tasas haya.
            val trend = readTrendContext(epochDay)

            val entities = outcome.rates.mapNotNull { resolved ->
                val source = RateSource.fromKey(resolved.rate.sourceKey) ?: return@mapNotNull null
                keepNewest(
                    candidate = resolved.rate.toEntity(
                        providerId = resolved.providerId,
                        previousClose = trend.previousCloseFor(source, resolved.rate.value),
                        fetchedAtMillis = outcome.fetchedAtMillis,
                    ),
                    stored = trend.stored[resolved.rate.sourceKey],
                )
            }

            if (entities.isEmpty()) {
                return@withTimeoutOrNull Result.Error(DataError.Parse(message = "Los proveedores no devolvieron tasas utilizables"))
            }

            // Commit atómico: tasas vigentes + cierres diarios en UNA transacción Room.
            // Antes eran dos upserts separados: un kill del proceso en el medio dejaba tasas
            // nuevas con cierres viejos y la tendencia corrupta hasta el día siguiente.
            //
            // La escritura va protegida a propósito: si Room la rechaza (archivo dañado, disco
            // lleno, base cerrada a mitad), el error vuelve clasificado y la UI lo cuenta en vez
            // de subir como excepción y matar al ViewModel que pidió el refresco.
            try {
                localDataSource.commitRateSync(
                    rates = entities,
                    closes = entities.map { entity -> entity.toDailyCloseEntity(epochDay) },
                )
            } catch (exception: SQLiteException) {
                logger.error(TAG, "La base local rechazó la escritura de la sincronización", exception)
                return@withTimeoutOrNull Result.Error(DataError.Storage(cause = exception))
            }

            // La caché volvió a tener datos: el aviso de reconstrucción deja de ser cierto.
            databaseRebuildTracker.markRecovered()

            // Retención del cierre diario: la tabla crece dos filas al día. La poda viaja con la
            // sincronización (y no en un trabajo aparte) para que no exista ninguna ruta que
            // escriba cierres sin aplicarle nunca el límite de antigüedad.
            pruneOldDailyCloses()

            if (outcome.failures.isNotEmpty()) {
                logger.warn(TAG, "Sincronización parcial: ${entities.size} tasas, ${outcome.failures.size} fallos")
            }

            val summary = SyncSummary(
                updatedSources = entities.mapNotNull { entity -> RateSource.fromKey(entity.source) },
                providerIds = outcome.providerIds,
                failures = outcome.failures,
                fetchedAtMillis = outcome.fetchedAtMillis,
            )
            lastSuccess = summary
            lastSuccessAtMillis = timeProvider.nowMillis()
            Result.Success(summary)
        } ?: Result.Error(DataError.Timeout(message = "La sincronización agotó el tiempo máximo"))

    /**
     * Contexto de tendencia de una pasada: cierres anteriores y valores vigentes, cada uno en
     * una sola consulta.
     */
    private class TrendContext(
        private val closes: Map<String, RateHistoryEntity>,
        private val currentValues: Map<String, Double>,
        /** Filas vigentes completas, por fuente: sirven para no pisar un dato mejor. */
        val stored: Map<String, CurrentRateEntity>,
    ) {
        /**
         * Cierre anterior en este orden:
         * 1. Última fila del cierre diario con día menor a hoy (el caso normal).
         * 2. El valor vigente previo, para que la primera sincronización ya muestre tendencia.
         */
        fun previousCloseFor(source: RateSource, currentValue: Double): Double? {
            closes[source.key]?.let { close -> return close.value }
            return currentValues[source.key]?.takeIf { value -> value != currentValue }
        }
    }

    /**
     * Lee la tendencia a prueba de fallos.
     *
     * Si no se puede leer (base en reconstrucción, fila ilegible), la sincronización continúa y
     * la flecha se queda sin dato: que un adorno de la UI impida guardar la tasa del día sería
     * peor que el adorno. El commit, en cambio, sí aborta: sin escritura no hay nada que contar.
     */
    private suspend fun readTrendContext(epochDay: Long): TrendContext =
        try {
            // Una sola lectura para las tres cosas (cierres, valores y filas completas).
            val current = localDataSource.currentRates()
            TrendContext(
                closes = localDataSource.previousCloses(epochDay)
                    .associateBy { close -> close.source },
                currentValues = current.associate { rate -> rate.source to rate.value },
                stored = current.associateBy { rate -> rate.source },
            )
        } catch (exception: SQLiteException) {
            logger.warn(
                TAG,
                "No se pudo leer el cierre anterior: la sincronización sigue sin tendencia",
                exception,
            )
            TrendContext(emptyMap(), emptyMap(), emptyMap())
        }

    /**
     * Decide qué se guarda cuando la lectura nueva choca con la que ya estaba.
     *
     * El caso real que lo motivó: el proveedor autoritativo del oficial no responde y el
     * respaldo devuelve un oficial de hace días. Sin esta guardia, comprobar fuentes (y el
     * propio refresco) **retrocedían** la tasa guardada a un valor más viejo que el que ya se
     * tenía, con la agravante de que la pantalla lo presentaba como recién comprobado.
     *
     * Reglas, en orden:
     * 1. Si el candidato tiene fecha de publicación **posterior**, gana siempre.
     * 2. Si es **anterior**, se conserva el guardado.
     * 3. Si el candidato trae fecha y lo guardado no, gana el candidato (más información).
     * 4. Con fechas iguales o candidato sin hora, manda la referencia declarada de la fuente:
     *    si lo guardado venía de ella y el candidato no, se conserva el guardado.
     *
     * Cuando se conserva el dato, **sí** se actualiza `fetchedAtMillis`: la fuente se miró y la
     * hora de comprobación tiene que reflejarlo, aunque el valor no cambie.
     */
    private fun keepNewest(candidate: CurrentRateEntity, stored: CurrentRateEntity?): CurrentRateEntity {
        if (stored == null || stored.source != candidate.source) return candidate

        val candidateUpdated = candidate.updatedAtMillis
        val storedUpdated = stored.updatedAtMillis
        val provablyNewer =
            candidateUpdated != null && storedUpdated != null && candidateUpdated > storedUpdated
        val provablyOlder =
            candidateUpdated != null && storedUpdated != null && candidateUpdated < storedUpdated

        val keepStored = when {
            // Más nueva: gana siempre.
            provablyNewer -> false
            // Más vieja: no pisa nunca lo guardado.
            provablyOlder -> true
            // Trae fecha y lo guardado no: es más información, la misma decisión que toma la
            // pasada (`isNewer` acepta un candidato fechado frente a un titular sin hora).
            candidateUpdated != null && storedUpdated == null -> false
            // Fechas iguales o candidato sin hora: manda la referencia declarada de la fuente.
            else -> isReference(stored) && !isReference(candidate)
        }
        if (!keepStored) return candidate

        return stored.copy(fetchedAtMillis = candidate.fetchedAtMillis)
    }

    /** `true` si la fila viene del proveedor que es la referencia declarada de su fuente. */
    private fun isReference(entity: CurrentRateEntity): Boolean =
        providerRegistry.isAuthoritative(entity.providerId, entity.source)

    private suspend fun pruneOldDailyCloses() {
        val keepFromEpochDay = timeProvider.today()
            .minusYears(AppConstants.DAILY_CLOSE_KEEP_YEARS)
            .toEpochDay()
        try {
            localDataSource.pruneDailyCloses(keepFromEpochDay)
        } catch (exception: SQLiteException) {
            // La poda es mantenimiento, no parte del commit: si falla, las tasas recién
            // guardadas siguen intactas y la próxima sincronización vuelve a intentarla.
            logger.warn(TAG, "No se pudo podar el cierre diario antiguo: ${exception.message}")
        }
    }

    /**
     * Elige el error que más explica al usuario.
     *
     * Con varios proveedores es normal acabar con un `Network` genérico (el DNS no resolvió)
     * y un `Http` concreto (el proveedor devolvió 404). Enseñar el genérico escondería la
     * causa real, y el usuario leería "sin conexión" cuando sí tenía conexión.
     */
    private fun mostInformativeFailure(failures: List<ProviderFailure>): DataError =
        failures.firstOrNull { failure -> failure.error !is DataError.Network }?.error
            ?: failures.firstOrNull()?.error
            ?: DataError.EmptyCache(message = "Los proveedores de tasas no respondieron")

    private companion object {
        const val TAG = "RateRepository"

        /** Reintentos de la lectura de Room antes de tirar de la última lectura en memoria. */
        const val RATE_FLOW_RETRY_ATTEMPTS = 2L

        /** Un respiro entre reintentos: deja que Room termine de reconstruir la base. */
        const val RATE_FLOW_RETRY_DELAY_MILLIS = 250L

        /**
         * Tiempo máximo total de una sincronización (todos los proveedores + escritura local).
         * Optimizado para velocidad con timeouts más agresivos: 15s es suficiente para
         * proveedores en paralelo con timeouts de 10s.
         */
        const val SYNC_TOTAL_TIMEOUT_MILLIS: Long = 15L * 1_000L

        /**
         * Ventana en la que una segunda pantalla reutiliza la pasada que acaba de terminar en
         * vez de repetirla. Diez segundos cubren el arranque (panel y calculadora abriéndose
         * juntos) y son demasiado pocos para que un refresco manual se coma un dato viejo.
         */
        const val SYNC_COALESCE_WINDOW_MILLIS: Long = 10_000L
    }
}
