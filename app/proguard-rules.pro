# ProGuard / R8 rules for inventory-telemetry-agent

# Conservar entidades del dominio para serialización JSON
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Mantener componentes instanciados por el sistema / WorkManager mediante reflexión
-keep class androidx.work.** { *; }
-keep class com.flotalamacarena.telemetry.infrastructure.work.TelemetryWorker { *; }
-keep class com.flotalamacarena.telemetry.infrastructure.receiver.BootReceiver { *; }
-keep class com.flotalamacarena.telemetry.TelemetryApplication { *; }

# Mantener reglas de OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
