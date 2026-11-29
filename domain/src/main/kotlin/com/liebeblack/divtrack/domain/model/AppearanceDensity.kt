package com.liebeblack.divtrack.domain.model

/**
 * Densidad de la interfaz beta: cuánto aire hay entre bloques.
 *
 * Es una preferencia de presentación, no de negocio, pero vive en el dominio porque viaja por
 * DataStore igual que el tema y la comparten la pantalla de Ajustes y el shell de la app.
 */
enum class AppearanceDensity {
    COMFORTABLE,
    COMPACT;

    companion object {
        fun fromStorage(value: String?): AppearanceDensity =
            entries.firstOrNull { density -> density.name == value } ?: COMFORTABLE
    }
}