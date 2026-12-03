package com.liebeblack.divtrack.domain.usecase

import com.liebeblack.divtrack.domain.model.ProviderDiagnostics
import com.liebeblack.divtrack.domain.repository.RateRepository
import javax.inject.Inject

/**
 * Chequea las fuentes contra sus APIs de verdad y devuelve el diagnóstico.
 *
 * Es una comprobación real, no un simulacro: cada fuente que responde con un valor válido se
 * guarda con la hora de la comprobación (aunque el número no cambie) y la que falla conserva
 * su dato anterior. Así el botón de Ajustes no solo informa de salud de red: deja la app con
 * la tasa recién comprobada. Usa el orden de consulta del usuario (o el automático) para que
 * el resultado refleje exactamente lo que haría la próxima sincronización.
 */
class DiagnoseProvidersUseCase @Inject constructor(
    private val repository: RateRepository,
) {
    suspend operator fun invoke(): ProviderDiagnostics = repository.testProviders()
}
