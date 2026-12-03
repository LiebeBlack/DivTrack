// Build raíz de DivTrack.
//
// IMPORTANTE (AGP 9): el plugin `org.jetbrains.kotlin.android` NO se declara ni se aplica.
// AGP 9 incorpora soporte de Kotlin integrado (built-in Kotlin) y el plugin antiguo es
// incompatible con el DSL nuevo. Los plugins de compilador de Kotlin que sí se aplican
// (Compose y kotlinx.serialization) van con la versión de Kotlin del catálogo, tal como
// documenta la guía oficial del compilador de Compose para AGP 9.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.androidx.room) apply false
}

/**
 * Hilt 2.61 —la última publicada— depende de `org.jetbrains.kotlin:kotlin-metadata-jvm`
 * 2.3.21, que solo sabe leer metadatos hasta 2.4.0. Con Kotlin 2.5.0 el procesador abortaba
 * con «Provided Metadata instance has version 2.5.0, while maximum supported version is
 * 2.4.0» y no había forma de arreglarlo desde el código de la app.
 *
 * La librería es la misma (lector de `@Metadata`), su API es estable y solo se adelanta la
 * versión en los classpaths donde corre el procesador. Así el proyecto usa Kotlin 2.5.0 hoy
 * y, cuando Hilt suba su dependencia, esta regla queda redundante y se puede borrar.
 */
subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
                useVersion(libs.versions.kotlin.get())
            }
        }
    }
}
