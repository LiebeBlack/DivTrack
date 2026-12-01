# ---------------------------------------------------------------------------
# Reglas R8 de DivTrack Lite (release).
# Reutiliza :data y :core:network (kotlinx.serialization + Retrofit + OkHttp),
# por lo que conserva los serializadores generados y las interfaces de servicio.
# ---------------------------------------------------------------------------

# --- kotlinx.serialization ---
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault, InnerClasses, Signature

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.liebeblack.divtrack.**$$serializer { *; }
-keepclassmembers class com.liebeblack.divtrack.** {
    *** Companion;
}
-keepclasseswithmembers class com.liebeblack.divtrack.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class * implements kotlinx.serialization.KSerializer { *; }

# --- Retrofit / OkHttp ---
-keepattributes Signature, Exceptions
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation interface com.liebeblack.divtrack.core.network.service.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- Corrutinas y stack traces legibles ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler { *; }
-keepnames class com.liebeblack.divtrack.domain.model.** { *; }
-keepnames class com.liebeblack.divtrack.core.common.error.DataError { *; }

-dontwarn java.lang.instrument.**
