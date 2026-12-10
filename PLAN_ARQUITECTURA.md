# 📐 Plan Maestro, Tecnología y Arquitectura — Agente Móvil de Telemetría
**Proyecto:** `inventory-telemetry-agent` — **Nivelado a Estándar Corporativo (Fase 5.18)**

Este documento define la **arquitectura limpia**, la **pila tecnológica**, los **controles de seguridad (Zero-Secrets / Fail-Closed)** y el **protocolo de sincronización** con `cross_Inventory`.

---

## 🔗 1. Conexión y Sincronización con `cross_Inventory`

El proyecto móvil vive desacoplado en su propio repositorio para no contaminar el monorepo Node/Angular con artefactos Gradle ni SDKs Android, manteniendo sincronización documental obligatoria:

* **Archivo Puente en `cross_Inventory`**: [`/home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md`](file:///home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md)
* **Bitácora Local**: [`BITACORA.md`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/BITACORA.md)
* **Matriz QA Viva**: [`GUIA_QA_PRUEBAS.md`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/GUIA_QA_PRUEBAS.md)
* **Perfiles y Reglas**: [`AGENTS.md`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/AGENTS.md)

---

## 🛠️ 2. Pila Tecnológica (Tech Stack)

Agente de servicio en segundo plano ultra-ligero y multi-marca (*Product Flavors* `flm` y `generic` White-Label) compatible desde terminales POS **Android 10/11+** (**Ciontek CS30**, **Topwise T6D**) hasta smartphones **Android 17**:

| Capa / Componente | Tecnología Seleccionada | Justificación Técnica |
| :--- | :--- | :--- |
| **Lenguaje Principal** | **Kotlin 2.x** | Tipado estricto (cero `Any`), nulabilidad segura y corrutinas en `Dispatchers.IO`. |
| **SDK Mínimo / Objetivo** | **API 29 (`minSdk`) ➔ API 35 (`targetSdk`)** | Cubre terminales POS corporativas y smartphones modernos. |
| **Ejecución en Fondo** | **Android Jetpack `WorkManager`** | Respeta `Doze Mode`, espera conectividad (`NetworkType.CONNECTED`) con backoff exponencial y sobrevive reinicios. |
| **Arranque Automático** | **`BootReceiver` (`LOCKED_BOOT_COMPLETED` / `BOOT_COMPLETED`)** | Reprograma las tareas periódicas (`60` min por defecto, rango `15–480` min) al encender el equipo. |
| **Ubicación Híbrida** | **Google `FusedLocation` + `LocationManager` AOSP** | Precisión satelital/celdas/Wi-Fi incluso en equipos AOSP sin Google Play Services, más detección *Anti-Mock GPS*. |
| **Almacenamiento Seguro** | **`EncryptedSharedPreferences` (`MasterKey` AES-256)** | Política **Fail-Closed**: cifra credenciales `dtv1.` en Android Keystore sin degradar jamás a texto plano. |
| **Cliente HTTP y TLS** | **`OkHttp` + `network_security_config.xml`** | `cleartextTrafficPermitted="false"` y CA de sistema en `release`; validación anti-SSRF (`ServerUrlValidator`). |
| **Lector QR Offline** | **`zxing-android-embedded` (cámara opcional)** | Lectura directa de tickets de enrolamiento `ADR-010` 100% offline sin depender de Play Services. |
| **Interfaz (UI)** | **Material Components (`DayNight` + `ViewBinding`)** | Login camuflado oscuro + panel de gestión adaptativo blanco limpio / modo oscuro, dividido en controladores `< 350` líneas. |

---

## 🏛️ 3. Arquitectura Hexagonal (4 Capas Estrictas, Archivos `< 600` Líneas)

1. **`domain/`** *(100% Kotlin puro — 0 imports de `android.*`)*:
   * `models/`: `DeviceConfig`, `TelemetryHeartbeat`, `DeviceHealthSnapshot`, `LocationPoint`, `HeartbeatResult`, `AdminAuthResult`, `EnrollmentTicketResult`, `UnenrollResult`.
   * `ports/`: `ConfigRepository`, `TelemetryGateway`, `LocationProvider`, `IpResolver`, `DeviceHealthProvider`.
2. **`application/`** *(100% Kotlin puro — 0 imports de `android.*`)*:
   * `usecases/`: `SendHeartbeatUseCase`, `EnrollWithTicketUseCase`, `UnenrollDeviceUseCase`, `SaveDeviceConfigUseCase`, `GetDeviceConfigUseCase`, `ValidateAdminPinUseCase`.
   * `validation/`: `ServerUrlValidator` (HTTPS obligatorio + bloqueo de hosts locales/IPs privadas en producción).
3. **`infrastructure/`** *(Adaptadores concretos)*:
   * `network/`: `HttpTelemetryGateway` (JSON tipado sin `Map<String, Any>`, logs sanitizados en `release`), `DeviceIpResolver`.
   * `location/`: `HybridLocationProvider`.
   * `device/`: `AndroidDeviceHealthProvider` (batería, carga, tipo de red).
   * `storage/`: `SecureConfigRepository` (Keystore AES-256 Fail-Closed).
   * `receiver/` & `work/`: `BootReceiver`, `TelemetryWorker`, `TelemetryWorkScheduler`.
   * `config/`: `AppBrandDefaults`.
4. **`presentation/`** *(UI modular `< 350` líneas por clase)*:
   * `MainActivity.kt` (~215 líneas): login camuflado, navegación `Tab`/`Enter`, recuperación visual.
   * `AdminConfigDialogController.kt` (~320 líneas): estado enrolado/pendiente, escaneo/pegado de ticket, intervalo, desvinculación sincronizada.
   * `PermissionFlowCoordinator.kt` (~135 líneas): permisos escalonados y cámara QR.
   * `QrScannerActivity.kt`: captura vertical dedicada.

---

## 🔐 4. Evolución de Fases Completadas

* **Fases 1–5.6**: Cimientos Gradle (`API 29–35`), arquitectura hexagonal, proveedor híbrido AOSP/Fused + anti-mock, `WorkManager` + `BootReceiver`, camuflaje `Servicios FLM`, hashing `SHA-256 + Salt` con `MessageDigest.isEqual`, autenticación híbrida (`/admin-auth`) y detección activa de sabotaje.
* **Fases 5.7–5.10**: Hardening Fase 1, manejo de bloqueo remoto `HTTP 429` (`Retry-After`), compilación `release` optimizada con R8 (`minifyEnabled = true`, `REQUIRE_HTTPS=true`, `network_security_config.xml` estricto sin `<debug-overrides>`).
* **Fases 5.11–5.14**: Diagnóstico de salud hardware/red, certificación física en Xiaomi `M2006C3MG` (`CONFORME` + `AUTO_NORMALIZADA`), compactación `ADR-009` e intervalo unificado (`60` min), reforma **White-Label** (`flm` vs `generic`) e ícono adaptativo centrado.
* **Fases 5.15–5.17**: Tokens individuales `dtv1.` + ticket QR efímero (`ADR-010`), rediseño UX/DayNight del panel sin `API Key`, lector QR offline (`QrScannerActivity`), desvinculación sincronizada (`DISPOSITIVO_DESVINCULADO` + `/devices/unenroll`, `ADR-011`) y navegación `Tab`/`Enter` del login.
* **Fase 5.18–5.19 (Nivelación Corporativa y Autoridad Única Online)**: Modularización de `MainActivity.kt` (`< 250` líneas), eliminación total de API Keys heredadas (`Zero-Secrets`), almacenamiento Keystore **Fail-Closed**, validación anti-SSRF (`ServerUrlValidator`), eliminación de `Any` en serialización HTTP, autoridad única en línea (`401` sin bypass local en equipos enrolados) con **Modo Diagnóstico Solo Lectura** offline, y actualización integral de matriz QA y manual.
