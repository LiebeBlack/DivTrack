package com.liebeblack.divtrack.domain.model

/** Densidad de diseño elegida para la interfaz beta. */
enum class AppearanceDensity {
    COMFORTABLE,
    COMPACT;

    companion object {
        fun fromStorage(value: String?): AppearanceDensity =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: COMFORTABLE
    }
}
