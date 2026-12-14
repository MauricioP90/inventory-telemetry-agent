# 📓 Bitácora de Desarrollo — `inventory-telemetry-agent`
**Agente Móvil de Telemetría y Geocercas (Flota La Macarena S.A.)**

Este documento es la **guía central y bitácora de seguimiento** del desarrollo del Agente Móvil Android. Registra el avance por fases, las decisiones técnicas tomadas, el estado de las pruebas en dispositivos reales y su sincronización con el proyecto principal `cross_Inventory`.

> [!NOTE]
> **Documento Espejo en el Proyecto Principal:**
> Este archivo está vinculado directamente con [`/home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md`](file:///home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md). Ambos deben mantenerse sincronizados al cierre de cada hito.

---

## 📡 1. Estado Actual del Entorno y Proyecto

* **Directorio del Proyecto**: `/home/tecnologia17/desarrollo/inventory-telemetry-agent`
* **Repositorios Remotos**:
  * GitLab Corporativo (`work`): `https://git.macarena.loc/mauricio.parra/inventory-telemetry-agent.git` (Rama: `main`) -> **Sincronizado en `fa4bef8`**.
  * GitHub (`origin`): `https://github.com/MauricioP90/inventory-telemetry-agent.git` (Rama: `main`) -> **En `fafc325` (pendiente de push de `fa4bef8`)**.
* **Java Runtime & Toolchain**: `OpenJDK 21.0.12` (`/usr/bin/java`) + Toolchain `JDK 17` (`~/.gradle/jdks`) -> **Listo**.
* **Android SDK Local**: `/home/tecnologia17/Android/Sdk` (`platforms;android-35`, `build-tools;35.0.0`, `build-tools;34.0.0`, `platform-tools`) -> **Instalado y Verificado**.
* **Instalador Compilado (`.apk`)**: `ServiciosFLM.apk` (18 MB en raíz, compilado el 12/Nov previo a Fase 5.7) y `app/build/outputs/apk/debug/app-debug.apk` -> **Pendiente recompilar con cambios de Fase 5.7+ y preparar build `release`**.
* **Credencial Administrativa**: Hash SHA-256 con Salt (`FLM#Admin2026`) + Bloqueo de fuerza bruta (3 intentos, 5 min) -> **Blindado y Verificado**.
* **Android Debug Bridge (ADB)**: `v1.0.41 (34.0.4)` (`/usr/lib/android-sdk/platform-tools/adb`) -> **Listo**.
* **Visualización en Monitor (Scrcpy)**: Proyección de pantalla y control por mouse de baja latencia sin apps extra en el celular -> **Disponible para instalación (`sudo apt install scrcpy`)**.
* **Backend Receptor (`inventory-node`)**: Endpoint `POST /api/telemetry/heartbeat` con autenticación `X-Device-Api-Key` -> **Operativo y Verificado**.
* **Notificaciones (Correo + WhatsApp Wasapi)**: Plantilla Meta `alerta_desviacion_inventario` (`2bf3b48b-b426-4a2e-9442-3b38a35f606a`) con banner `monitoreo.jpeg` y botón Google Maps -> **Operativo y Verificado**.
* **Dispositivos Objetivo**:
  * 📱 **Dispositivo de Pruebas Inicial**: Smartphone del usuario con **Android 17**.
  * 📟 **Dispositivos de Producción**: Terminales POS (**Ciontek CS30**, **Topwise T6D**) y equipos corporativos con **Android 11+ (API 30+)**.

---

## 🗺️ 2. Hoja de Ruta y Checklist de Fases

| Fase | Descripción del Hito | Archivos Clave | Estado | Sincronizado con `AGENTE_TELEMETRIA_MOVIL.md` |
| :---: | :--- | :--- | :---: | :---: |
| **Fase 0** | **Planeación, Arquitectura y Roles**: Creación de `PLAN_ARQUITECTURA.md`, `AGENTS.md`, `BITACORA.md` y enlace con `cross_Inventory`. | `PLAN_ARQUITECTURA.md`, `AGENTS.md`, `BITACORA.md` | ✅ **Completado** | ✅ Sí (06/Nov/2026) |
| **Fase 1** | **Estructura Base Android & Gradle**: Configuración de `build.gradle.kts` (`minSdk 29`, `targetSdk 35`), `AndroidManifest.xml`, recursos corporativos y `network_security_config.xml`. | `build.gradle.kts`, `AndroidManifest.xml`, `network_security_config.xml` | ✅ **Completado** | ✅ Sí (09/Nov/2026) |
| **Fase 2** | **Capa de Dominio, Aplicación y Persistencia con PIN**: Entidades puras, puertos, casos de uso (`ValidateAdminPinUseCase` con PIN `2026`, `SendHeartbeatUseCase`) y persistencia cifrada (`SecureConfigRepository`). | `domain/*`, `application/*`, `SecureConfigRepository.kt` | ✅ **Completado** | ✅ Sí (09/Nov/2026) |
| **Fase 3** | **Proveedor de Ubicación Híbrido, Cliente HTTP y Guía QA**: Ubicación híbrida (Google Fused + LocationManager nativo AOSP), Anti-Mock GPS, `HttpTelemetryGateway` y [`GUIA_QA_PRUEBAS.md`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/GUIA_QA_PRUEBAS.md). | `HybridLocationProvider.kt`, `HttpTelemetryGateway.kt`, `GUIA_QA_PRUEBAS.md` | ✅ **Completado** | ✅ Sí (09/Nov/2026) |
| **Fase 4** | **Demonio de Arranque y Ciclo Periódico**: `BootReceiver` (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`) y `TelemetryWorker` (`WorkManager` con `NetworkType.CONNECTED` y backoff exponencial). | `BootReceiver.kt`, `TelemetryWorker.kt`, `TelemetryWorkScheduler.kt` | ✅ **Completado** | ✅ Sí (09/Nov/2026) |
| **Fase 5** | **Interfaz UI, Compilación `.apk` y Prueba en Vivo**: Pantalla de estado con ViewBinding, modal de enrolamiento con PIN `2026`, gestión de permisos escalonados y compilación de `app-debug.apk`. | `MainActivity.kt`, `activity_main.xml`, `app-debug.apk` | ✅ **Completado** | ✅ Sí (10/Nov/2026) |
| **Fase 5.2** | **Camuflaje Anti-Tampering & UI Corporativa `Servicios FLM`**: Rediseño estilo portal corporativo oscuro con microbús de Flota La Macarena, bloqueo total a operarios de taquilla y acceso protegido para TI. | `MainActivity.kt`, `activity_main.xml`, `dialog_admin_config.xml`, `colors.xml`, `strings.xml` | ✅ **Completado** | ✅ Sí (10/Nov/2026) |
| **Fase 5.3** | **Blindaje Criptográfico & Anti-Fuerza Bruta**: Hashing SHA-256 + Salt (`FLM#Admin2026`), rate limiting de 3 intentos / bloqueo de 300s, mensaje disuasorio neutral y suite de pruebas unitarias al 100%. | `ValidateAdminPinUseCase.kt`, `ValidateAdminPinUseCaseTest.kt`, `MainActivity.kt` | ✅ **Completado** | ✅ Sí (10/Nov/2026) |
| **Fase 5.4** | **Perfeccionamiento de Camuflaje (Login Realista & Recuperación)**: Eliminación del gesto en microbús (ilustración estática), unificación en Acceso 1 (`FLM#Admin2026`), respuestas de error estándar de login (*"Usuario o contraseña incorrectos"*) y modal creíble de recuperación de credenciales hacia Mesa de Ayuda. | `MainActivity.kt`, `dialog_forgot_password.xml`, `strings.xml`, `ServiciosFLM.apk` | ✅ **Completado** | ✅ Sí (12/Nov/2026) |
| **Fase 5.5** | **Autenticación Administrativa Híbrida (Remota Backend + Offline Fallback)**: Integración con `POST /api/telemetry/admin-auth` para delegar la autoridad de credenciales a `inventory-node` evitando secuestro de terminales, con fallback local resiliente a SHA-256 cuando no hay red. | `AdminAuthResult.kt`, `TelemetryGateway.kt`, `HttpTelemetryGateway.kt`, `ValidateAdminPinUseCase.kt` | ✅ **Completado** | ✅ Sí (12/Nov/2026) |
| **Fase 5.6** | **Detección Activa de Sabotaje (Permisos Revocados & GPS Apagado)**: Supervisión activa de permisos en Android (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`) y estado de GPS. Si se revocan o apagan, no detiene el agente: emite de inmediato un latido de emergencia con `tamperingAlert`, últimas coordenadas válidas e IP hacia `POST /api/telemetry/heartbeat`. | `SendHeartbeatUseCase.kt`, `LocationProvider.kt`, `HybridLocationProvider.kt`, `HttpTelemetryGateway.kt` | ✅ **Completado** | ✅ Sí (12/Nov/2026) |
| **Fase 5.7** | **Auditoría de Seguridad Integral & Hardening Fase 1**: Comparación en tiempo constante (`MessageDigest.isEqual`) en verificación offline del PIN, confinamiento de CA de usuario a `<debug-overrides>` en `network_security_config.xml`, y fail-safe de `SESSION_SECRET` en backend (`fa4bef8`). | `ValidateAdminPinUseCase.kt`, `network_security_config.xml`, `inventory-node/src/index.ts` | ✅ **Completado** | ✅ Sí (17/Nov/2026) |
| **Fase 5.8** | **Evolución Backend/Web en `cross_Inventory`**: Hashing `scrypt` en `admin_password`, `adminAuthRateLimiter` (`429` tras 5 intentos/15m), regla `TipoActivo.admiteTelemetria`, migración `1783500000000` + `PATCH /controversies/:id/resolve` + auto-normalización `CONFORME` (`AUTO_NORMALIZADA`), `GET /api/health` y certificación QA/E2E (`QA-TEL-01..04`, `QA-SEC-06`). | `cross_Inventory` (`inventory-node`, `inventory-angular`) | ✅ **Certificado en Backend** | ✅ Sí (30/Nov/2026) |
| **Fase 5.9** | **Manejo Explícito de HTTP `429 Too Many Requests`**: Soporte de `AdminAuthResult.RateLimited`, parseo de cabecera `Retry-After` y `retryAfterSeconds` en `HttpTelemetryGateway`, bloqueo remoto sin fallback silencioso en `ValidateAdminPinUseCase` y aviso al técnico en `MainActivity`. | `AdminAuthResult.kt`, `HttpTelemetryGateway.kt`, `ValidateAdminPinUseCase.kt`, `MainActivity.kt`, `strings.xml` | ✅ **Completado** | ✅ Sí (01/Dic/2026) |
| **Fase 5.10** | **Preparación de Build `release` para Producción (`svcoinv`)**: Aislamiento estricto de `network_security_config.xml` (`src/main` solo HTTPS/system CA; `src/debug` HTTP local/user CA), `BuildConfig` diferenciado (`https://inventario.flotalamacarena.com` y `REQUIRE_HTTPS=true` en `release`), soporte `secrets.properties` y `release-key.properties`, reglas R8 para `TelemetryWorker`/`BootReceiver`, y corrección en backend `RoleMiddleware.ts` (`DEVICE_TELEMETRY_API_KEY \|\| TELEMETRY_API_KEY`). Compilado `app-release-unsigned.apk` (3.6 MB). | `app/build.gradle.kts`, `proguard-rules.pro`, `src/debug/res/xml/network_security_config.xml`, `SaveDeviceConfigUseCase.kt`, `RoleMiddleware.ts` | ✅ **Preparado (pendiente firma `.jks` y clave real de `svcoinv`)** | ✅ Sí (01/Dic/2026) |
| **Fase 5.11** | **Telemetría de Diagnóstico de Hardware y Conectividad (E2E)**: Captura nativa en Android (`AndroidDeviceHealthProvider`) y persistencia/visualización en `cross_Inventory` de `precisionMetros`, `gpsProveedor`, `bateriaNivel`, `bateriaCargando`, `redTipo` e `isMock` explícito con migración `1783600000000`. | `DeviceHealthSnapshot.kt`, `AndroidDeviceHealthProvider.kt`, `SendHeartbeatUseCase.kt`, `1783600000000-AddTelemetryDeviceDiagnostics.ts`, `telemetria-tab.component.html`, `inventory-table.component.ts` | ✅ **Completado** | ✅ Sí (09/Dic/2026) |
| **Fase 5.12** | **Certificación de Regresión Física en Vivo (Xiaomi `M2006C3MG` / Placa `1528-003000`)**: Validación E2E vía `adb reverse` de latido `CONFORME` (`0.10 km`), persistencia real de diagnóstico (`10.83–10.92 m`, `fused`, batería `51–53%` cargando, red `CELULAR`) y transición automática `CONTROVERSIA_UBICACION (PENDIENTE)` ➔ `RESUELTA (AUTO_NORMALIZADA)`. | Dispositivo físico + `inventory-node` + PostgreSQL | ✅ **Certificado en Smartphone** *(pendiente réplica en POS Android 11)* | ✅ Sí (09/Dic/2026) |
| **Fase 5.13** | **Normalización Cruzada y Compactación `CONFORME` (ADR-009)**: Intervalo predeterminado unificado a `60` min (`15..480` min) en agente móvil (`DeviceConfig.kt`, `MainActivity.kt`, `dialog_admin_config.xml`, `MANUAL_USUARIO.md`) + implementación de `refreshConformingSnapshot()` en `inventory-node` (`4bc7c58`, `test:security` 72/72). | `DeviceConfig.kt`, `MainActivity.kt`, `dialog_admin_config.xml`, `MANUAL_USUARIO.md`, `RegisterDeviceHeartbeat.ts` | ✅ **Completado y Certificado** | ✅ Sí (09/Dic/2026) |
| **Fase 5.14** | **Reforma White-Label Multi-Marca (`flm` vs `generic`) & Pulido UI/UX**: Desacoplamiento de identidad visual y textos hacia tokens semánticos (`brand_primary`, `brand_secondary_*`, `img_brand_logo`), creación de `productFlavors` (`flm` conserva microbús con ícono adaptativo centrado `#1A3254` y `prefs` existentes; `generic` entrega base neutral de **3.4 MB** en release con vector propio y `secrets.properties` configurable), más pulido de login (`➔ INGRESAR` centrado y toggle de contraseña). | `app/build.gradle.kts`, `AppBrandDefaults.kt`, `src/main/res/*`, `src/flm/res/*`, `src/generic/res/*`, `MANUAL_USUARIO.md` | ✅ **Completado y Verificado** | ✅ Sí (09/Dic/2026) |
| **Fase 5.15** | **Tokens Individuales por Dispositivo (`dtv1`) y Enrolamiento por Ticket Único (Lado Móvil + Spec Conjunta)**: Modelos (`EnrollmentTicketResult`, `DeviceConfig.usesIndividualToken`), `EnrollWithTicketUseCase` (soporta código corto `ENR-...` y JSON QR), `HttpTelemetryGateway.redeemEnrollmentTicket` (`POST /api/telemetry/devices/enroll`), manejo de token revocado `401/403` y UI en `dialog_admin_config.xml` + `MainActivity`. | `EnrollmentTicketResult.kt`, `EnrollWithTicketUseCase.kt`, `HttpTelemetryGateway.kt`, `SecureConfigRepository.kt`, `dialog_admin_config.xml`, `MainActivity.kt` | ✅ **Móvil Listo (30/30 tests)** · ⏳ **Pendiente Backend/Web en `cross_Inventory`** | ✅ Sí (09/Dic/2026) |
| **Fase 5.16** | **Rediseño UX/UI del Panel de Gestión, Tema DayNight y Lector QR Offline**: Eliminación visual de `API Key`, URL del servidor colapsable, flujo guiado por estado (*Placa ➔ Ingreso de Ticket (`Vigencia: 10 min`) + botón `Leer código QR` (`QrScannerActivity` con `zxing-android-embedded` 100% offline, cámara opcional) + campo `Código ENR-...` con pegado rápido ➔ Intervalo*), credencial simplificada a `"Token activo"`, preservación segura de `tokenPrefix` en `SaveDeviceConfigUseCase`, y soporte **Blanco Limpio / Modo Oscuro**. | `colors.xml`, `values-night/colors.xml`, `QrScannerActivity.kt`, `AndroidManifest.xml`, `build.gradle.kts`, `dialog_admin_config.xml`, `MainActivity.kt`, `SaveDeviceConfigUseCase.kt` | ✅ **Completado y Verificado (31/31 tests en ambos flavors)** | ✅ Sí (09/Dic/2026) |
| **Fase 5.17** | **Desvinculación Sincronizada (Latido + Notificación + Revocación Remota `ADR-011`) y Navegación Login**: Nuevo `UnenrollDeviceUseCase` + `HttpTelemetryGateway.unenrollDevice` (emite latido `DISPOSITIVO_DESVINCULADO` y llama a `POST /api/telemetry/devices/unenroll` antes de limpiar local; auto-limpieza en `SendHeartbeatUseCase` si token `dtv1` recibe `HTTP 401`). Reordenado `activity_main.xml` (`Contraseña ➔ INGRESAR ➔ ¿Olvidó su contraseña?`) con foco `Tab`/`Enter` directo. | `UnenrollResult.kt`, `UnenrollDeviceUseCase.kt`, `SendHeartbeatUseCase.kt`, `HttpTelemetryGateway.kt`, `MainActivity.kt`, `activity_main.xml` | ✅ **Móvil Listo (36/36 tests en ambos flavors)** · ⏳ **Pendiente endpoint `/devices/unenroll` en `inventory-node`** | ✅ Sí (10/Dic/2026) |
| **Fase 5.18** | **Nivelación Arquitectónica, Hardening Zero-Secrets y QA Vivo**: Modularización de `MainActivity.kt` (`741 ➔ 248` líneas) extrayendo `AdminConfigDialogController.kt` y `PermissionFlowCoordinator.kt` (**0** archivos `>= 600` líneas), eliminación de `DEFAULT_API_KEY` literal, almacenamiento Keystore AES-256 **Fail-Closed** (sin fallback plano), `ServerUrlValidator` anti-SSRF en `release`, eliminación de `Any` en `HttpTelemetryGateway.kt` + logs sanitizados, y actualización de `GUIA_QA_PRUEBAS.md` + `PLAN_ARQUITECTURA.md`. | `AdminConfigDialogController.kt`, `PermissionFlowCoordinator.kt`, `MainActivity.kt`, `ServerUrlValidator.kt`, `SecureConfigRepository.kt`, `HttpTelemetryGateway.kt`, `DeviceConfig.kt`, `GUIA_QA_PRUEBAS.md`, `PLAN_ARQUITECTURA.md` | ✅ **Completado y Certificado (40/40 tests en `flm` y `generic`)** | ✅ Sí (10/Dic/2026) |
| **Fase 5.19** | **Autoridad Única Online + Offline en Solo Lectura + Recuperación de Token Revocado**: Eliminación de bypass con clave local cuando un equipo enrolado recibe `401` por contraseña TI inválida (`ValidateAdminPinUseCase`), **Modo Diagnóstico (Solo Lectura)** offline en equipos ya vinculados, y recuperación automática cuando `401` proviene de token `dtv1.` revocado en el portal (`DeviceTokenRevoked` limpia config local y habilita clave de aprovisionamiento para re-vincular por QR). | `AdminAuthResult.kt`, `HttpTelemetryGateway.kt`, `ValidateAdminPinUseCase.kt`, `MainActivity.kt`, `AdminConfigDialogController.kt`, `dialog_admin_config.xml`, `MANUAL_USUARIO.md` | ✅ **Completado y Certificado (42/42 tests en `flm` y `generic`)** | ✅ Sí (10–11/Dic/2026) |

---

## 🧠 3. Registro de Decisiones de Diseño (ADR)

### ADR-001: Separación de Repositorio con Documento Puente (06/Nov/2026)
* **Contexto**: Incluir el proyecto Android dentro de `cross_Inventory` añadiría archivos de compilación móvil, cachés de Gradle y configuraciones de SDK ajenas al stack Node/Angular.
* **Decisión**: Alojar la aplicación en `/home/tecnologia17/desarrollo/inventory-telemetry-agent` (siguiendo el mismo patrón exitoso de `/home/tecnologia17/desarrollo/inventory-e2e`) y mantener sincronizado `/home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md`.

### ADR-002: Compatibilidad Unificada Android 11+ a Android 17 mediante `WorkManager` (06/Nov/2026)
* **Contexto**: El celular de pruebas corre **Android 17** mientras que las terminales POS corren **Android 11+**. Las versiones modernas de Android restringen severamente el lanzamiento de servicios en segundo plano desde `BOOT_COMPLETED`.
* **Decisión**: Utilizar `WorkManager` con restricción `NetworkType.CONNECTED` al recibir `BOOT_COMPLETED`, combinado con el permiso `"Permitir todo el tiempo"` (`ACCESS_BACKGROUND_LOCATION`) y exención de optimización de batería otorgados una única vez durante el enrolamiento de TI.

### ADR-003: Bloqueo de Interfaz por PIN Administrativo de TI (06/Nov/2026)
* **Contexto**: El operario de una POS o custodio de un equipo no debe poder cambiar el número de placa del activo ni desactivar los reportes.
* **Decisión**: La interfaz principal abre siempre en **Modo Solo Lectura** (mostrando Placa, Estado y botón manual *"Sincronizar Ahora"*). Cualquier cambio de Placa, Servidor o API Key exige ingresar el PIN de TI.

### ADR-004: Emulación e Inspección Visual en Tiempo Real vía `scrcpy` en Dispositivo Físico (10/Nov/2026)
* **Contexto**: En máquinas corporativas con restricciones de virtualización por hardware (`/dev/kvm`), ejecutar un emulador de Android Studio consume de 4 a 6 GB de RAM y puede ralentizar el equipo. Además, se requiere un flujo rápido de iteración visual para ajustar la interfaz corporativa.
* **Decisión**: Adoptar **`scrcpy`** conectado por cable USB al celular de prueba. Permite proyectar la pantalla del dispositivo a 60 FPS en el monitor de Linux con control total por mouse/teclado, sin instalar aplicaciones adicionales en el teléfono móvil y permitiendo ciclos de compilación incremental de 3 a 5 segundos (`./gradlew installDebug`).

### ADR-005: Camuflaje de Interfaz y Ocultamiento de Telemetría (Security by Camouflage) (10/Nov/2026)
* **Contexto**: Mostrar que la aplicación es de "Telemetría", "GPS" o "Geocercas" en el menú o pantalla principal alerta a cualquier operario o custodio no autorizado, facilitando intentos de evasión, desactivación de ubicación o sabotaje del servicio.
* **Decisión**: Reemplazar la identidad visible de la aplicación por **`Servicios FLM`** con un diseño de login corporativo oscuro y la ilustración oficial del microbús de Flota La Macarena. Cualquier intento de inicio de sesión no autorizado emite un mensaje neutral: *"Acceso restringido: Contacte al Administrador de TI."* El panel técnico de telemetría y enrolamiento queda completamente oculto y solo se desbloquea con la credencial de TI o un gesto administrativo discreto.

### ADR-006: Hashing Criptográfico SHA-256 con Salt y Rate Limiting para Acceso Administrativo (10/Nov/2026)
* **Contexto**: Un PIN numérico corto de 4 dígitos (`2026`) es vulnerable a adivinación casual o deducción en taquilla. Almacenar credenciales en texto claro dentro del binario descompilable también es inseguro.
* **Decisión**:
  1. Utilizar un hash criptográfico unidireccional **SHA-256** complementado con una sal fija interna (`FLM_TELEMETRY_SALT_2026_MACARENA`).
  2. Contraseña Maestra de TI: `FLM#Admin2026` (Hash verificado: `85f7c912e02e64abe758c264adaa3140cfd57f18e20ec71ee3777c1b2770472c`).
  3. Protección activa anti-fuerza bruta en `ValidateAdminPinUseCase`: al acumular 3 intentos fallidos consecutivos, el sistema se bloquea por 300 segundos (5 minutos) rechazando cualquier intento adicional.
  4. Mensaje disuasorio: *"Acceso restringido: Contacte al Administrador de TI."*

### ADR-007: Centralización de Autenticación de Administración en el Backend (12/Nov/2026)
* **Contexto**: Permitir que la clave administrativa se cambie localmente en el dispositivo crea el riesgo de secuestro de terminal (*Device Takeover*) si alguien la descubre y bloquea al personal de TI.
* **Decisión**:
  1. No permitir cambios de contraseña aislados en el dispositivo móvil.
  2. Centralizar la autoridad de la contraseña técnica en el servidor (`POST /api/telemetry/admin-auth` en `inventory-node`), permitiendo que TI revoque o cambie la clave en el backend para toda la flota en segundos.
  3. **Jerarquía Dual de Seguridad**:
     * **Con Internet / Online**: La app consulta al servidor y valida contra la contraseña vigente en la base de datos (`telemetry_settings.admin_password`, ej. `FLM#Admin2029`), cambiable desde el portal web en Catálogos -> Telemetría.
     * **Sin Internet / Offline**: Si el dispositivo está en una bodega sin Wi-Fi o sin chip 4G, hace *fallback* al hash seguro SHA-256 local con la llave de emergencia (`FLM#Admin2026`).
  4. La app permite validar en línea incluso antes del enrolamiento formal (usando el endpoint predeterminado `http://localhost:3000` o la URL configurada), asegurando que el técnico de TI siempre pueda usar la clave vigente del portal web.
* **Procedimiento Operativo para Rotar la Contraseña**:
  1. El Administrador de TI edita la variable `TELEMETRY_ADMIN_PASSWORD` en el `.env` del servidor `inventory-node` o cambia la clave directamente en la interfaz web de Catálogos.
  2. Todas las terminales POS y smartphones exigen la nueva contraseña de inmediato al estar en línea, invalidando la anterior sin tocar ningún equipo en campo.

### ADR-008: Detección Activa de Sabotaje sin Falla Silenciosa (12/Nov/2026)
* **Contexto**: Un operario podría intentar evadir el rastreo entrando a los Ajustes de Android y revocando los permisos de ubicación a la app, o apagando el interruptor de GPS en la barra de notificaciones. Si el agente simplemente espera permisos o se queda en silencio, el equipo se vuelve invisible sin que TI se entere.
* **Decisión**:
  1. Los permisos de red (`INTERNET`, `ACCESS_NETWORK_STATE`) son permisos normales de instalación que el usuario **no puede revocar** en Android.
  2. Ante la falta de permisos de GPS (`!hasLocationPermission()`) o sensor apagado (`!isLocationEnabled()`), el caso de uso `SendHeartbeatUseCase` genera inmediatamente un latido de emergencia con el campo `tamperingAlert: "PERMISOS_UBICACION_REVOCADOS"` o `"GPS_DESACTIVADO"`.
  3. Se envían las últimas coordenadas GPS válidas guardadas en almacenamiento seguro junto a la IP local de conexión.
  4. El servidor `inventory-node` clasifica este latido como `CONTROVERSIA_UBICACION` y dispara la alerta inmediata a WhatsApp vía Wasapi, reutilizando la plantilla oficial de Meta.

### ADR-009: Fe de Vida en Móvil + Compactación por Transición de Estado en Backend (09/Dic/2026 — ✅ Implementado)
* **Contexto**: Un dispositivo fijo en oficina sin moverse durante meses generaría miles de filas repetidas en `activo_telemetry_logs` si se inserta cada latido `CONFORME`. Sin embargo, si el cliente dejara de reportar o no se actualizara nada en sede, se perdería la **fe de vida (*liveness*)** (imposible detectar si apagaron el POS o desinstalaron la app) y quedarían obsoletos la batería, red e IP o los cambios de sede hechos en la web.
* **Decisión**:
  1. **En el agente móvil (`inventory-telemetry-agent`)**: el dispositivo sigue enviando su latido periódico como prueba de vida y actualización de hardware; se ajustó el intervalo predeterminado a **`60` minutos** (rango `15..480` min) para optimizar batería y datos 4G en campo.
  2. **En el backend (`inventory-node` — commit `4bc7c58`)**: implementado `refreshConformingSnapshot()` con `ormRepo.update(...)` explícito sobre `reportedAt` y métricas cuando `previousLog.status === 'CONFORME'` y el nuevo latido es `CONFORME` en la misma sede (`(a ?? null) === (b ?? null)`) y sin sabotaje; **`INSERT`** en primer reporte, transiciones de estado, cambio de sede o alertas anti-sabotaje (`test:security` 72/72). Ver detalles en [`docs/AGENTE_TELEMETRIA_MOVIL.md`](file:///home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md).

### ADR-010: Tokens Individuales por Dispositivo (`dtv1`) y Tickets Efímeros de Enrolamiento (09/Dic/2026)
* **Contexto**: Una clave `DEVICE_TELEMETRY_API_KEY` compartida entre todos los equipos (o compilada dentro del `.apk` en `secrets.properties`) genera un radio de impacto global: si se extrae de una terminal o APK, permite falsificar latidos para cualquier placa de la flota y obliga a re-enrolar todos los equipos si se rota.
* **Decisión**:
  1. **Tokens individuales por dispositivo (`dtv1.<tokenId>.<secret>`)**: cada POS/celular obtiene al enrolarse un token exclusivo ligado estrictamente a su única `placa`/`activo_id`, validado en backend por hash SHA-256 + `timingSafeEqual` y revocable individualmente con 1 clic sin afectar el resto de la flota.
  2. **Aprovisionamiento sin secretos compartidos (`POST /api/telemetry/devices/enroll`)**: el administrador genera en la web un ticket efímero de 1 solo uso (`TTL = 10 min`, formato código corto `ENR-XXXX-XXXX` y QR JSON `{v, serverUrl, placa, enrollmentCode}`). El agente móvil lo canjea y guarda el `deviceToken` resultante cifrado en `EncryptedSharedPreferences`.
  3. **Cero dependencias pesadas en móvil**: `EnrollWithTicketUseCase` admite tanto código corto como JSON pegado del QR manteniendo el build `generic` release en **3.4 MB** (`30/30` tests unitarios por flavor). Ver especificación completa para `inventory-node` + `inventory-angular` en la **Sección 10** de [`docs/AGENTE_TELEMETRIA_MOVIL.md`](file:///home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md).

---

## 🧪 4. Guía Rápida para Pruebas y Ajustes Visuales con el Celular (Fase 5)

Podemos probar y ajustar la interfaz desde tu celular con **Android 17**:

1. **Vía Cable USB con `scrcpy` y `adb` (Flujo Recomendado de Alta Velocidad)**:
   * Activar *Depuración por USB* en el celular y conectar por cable.
   * Instalar `scrcpy` en la máquina: `sudo snap install scrcpy`.
   * Habilitar el túnel inverso al backend local: `adb reverse tcp:3000 tcp:3000`.
   * Proyectar la pantalla en vivo: `scrcpy`.
   * Instalar el APK compilado: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
   * Cada ajuste visual en XML o Kotlin se refleja en ~4 segundos con `./gradlew installDebug`.
2. **Vía Wi-Fi / Descarga Directa del `.apk`**:
   * Copiar el `.apk` al celular, instalarlo y apuntar la URL del servidor a la IP local del computador (`http://192.168.x.x:3000`).

---

## 🎯 5. Reporte de Certificación de Campo en Vivo (Prueba E2E Exitosa)

Se certificó el flujo completo de telemetría y geocercas en el dispositivo móvil Xiaomi con **Android 17**:

* **Dispositivo de Prueba**: Smartphone Físico conectado por USB (`adb reverse tcp:3000 tcp:3000`).
* **Activo Evaluado**: Placa `1528-007885`.
* **Sede Esperada (Asignada en BD)**: **ACACIAS** (`lat: 3.9866, lon: -73.7645`, radio permitido 200m).
* **Ubicación Real Capturada por el GPS del Celular**: Bogotá (`lat: 4.70945, lon: -74.06176`).
* **Desviación Calculada por el Backend**: **86.87 km** de distancia de la sede autorizada.
* **Resultado del Heartbeat (`POST /api/telemetry/heartbeat`)**:
  * Status: `201 Created`
  * Clasificación: `CONTROVERSIA_UBICACION` (`isAuthorized: false`)
  * Registro en PostgreSQL (`activo_telemetry_logs`): Guardado con UUID y traza completa.
  * Alerta WhatsApp Meta (Wasapi): Enviada exitosamente (`alert_sent: true`, UUID `9a54d1b8-c001-4efc-b4ea-b5e2e815b89b`) con plantilla corporativa y enlace a Google Maps.

---

## 📦 6. Ubicación de Archivos para Descarga y Distribución (`.apk`)

* **En el Computador (Linux)**:
  * 📁 Acceso directo: [`/home/tecnologia17/desarrollo/inventory-telemetry-agent/ServiciosFLM.apk`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/ServiciosFLM.apk) *(18 MB)*
  * 📁 Salida Gradle Debug: [`/home/tecnologia17/desarrollo/inventory-telemetry-agent/app/build/outputs/apk/debug/app-debug.apk`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/build/outputs/apk/debug/app-debug.apk)
* **En el Celular (Almacenamiento Interno)**:
  * 📁 Carpeta Descargas: `/sdcard/Download/ServiciosFLM.apk` *(Listo para abrir con el Administrador de Archivos)*

---

## 🛡️ 7. Auditoría de Seguridad Integral y Endurecimiento (Hardening Fase 1)

* **Fecha de Ejecución**: Noviembre 2026.
* **Calificación Obtenida**: 8.6 / 10 (Sólida).
* **Documento Detallado**: [`INFORME_AUDITORIA_SEGURIDAD_FLM.md`](file:///home/tecnologia17/.gemini/antigravity/brain/11c647b2-f3ad-4fa8-80fb-22eecacb7d64/INFORME_AUDITORIA_SEGURIDAD_FLM.md).
* **Mejoras Implementadas en Fase 1**:
  1. **Agente Móvil (`inventory-telemetry-agent`)**:
     * `ValidateAdminPinUseCase.kt`: Implementación de comparación en tiempo constante con `MessageDigest.isEqual(...)` para mitigar ataques de temporización (*timing attacks*) sobre el hash del PIN administrativo.
     * `network_security_config.xml`: Restricción estricta de certificados de usuario únicamente al bloque `<debug-overrides>`. En producción (`base-config`), solo se aceptan certificados raíz del sistema, previniendo intercepción HTTPS mediante proxies con CA de usuario.
     * Pruebas unitarias: 100% exitosas con `./gradlew test` (51 tareas procesadas sin errores).
  2. **Backend Central (`inventory-node`)**:
     * `src/index.ts`: Validación a prueba de fallos (*fail-safe*) que bloquea el arranque en producción si `SESSION_SECRET` está ausente o utiliza el valor por defecto.
     * `PasswordHasher.ts` & `test_security_suite.ts`: Verificación exitosa de los 14 casos de prueba de seguridad (scryptSync, timingSafeEqual, validación binaria por Magic Bytes, protección contra path traversal y caducidad de enlaces mágicos).

---

## 🚀 8. Checklist de Continuación y Pendientes Inmediatos (Sincronizado 01/Dic/2026)

Alineado con la **Sección 7** de [`docs/AGENTE_TELEMETRIA_MOVIL.md`](file:///home/tecnologia17/desarrollo/cross_Inventory/docs/AGENTE_TELEMETRIA_MOVIL.md):

1. ~~**Manejo explícito de HTTP `429 Too Many Requests` (`adminAuthRateLimiter`)**~~ ✅ **(Completado en Fase 5.9 — 01/Dic/2026)**:
   * Actualizados `AdminAuthResult.kt`, `HttpTelemetryGateway.kt`, `ValidateAdminPinUseCase.kt`, `MainActivity.kt` y `strings.xml` para interpretar `Retry-After` / `retryAfterSeconds`, bloquear localmente durante la ventana del servidor sin hacer *fallback* silencioso y mostrar el tiempo restante al técnico.
2. **Preparación de Build `release` para Producción (`svcoinv`)** — ⏳ **Código listo; pendiente firma `.jks` y secreto final de `svcoinv` (Fase 5.10 — 01/Dic/2026)**:
   * ✅ **Completado en código**: compilación `release` configurada con `https://inventario.flotalamacarena.com`, `REQUIRE_HTTPS=true`, `network_security_config.xml` aislado (sin `cleartextTraffic` ni `<debug-overrides>`), reglas R8 (`app-release-unsigned.apk` generado en `3.6 MB`), plantillas `secrets.properties.example` / `release-key.properties.example`, y corrección en `inventory-node/RoleMiddleware.ts` para leer `DEVICE_TELEMETRY_API_KEY` (con respaldo a `TELEMETRY_API_KEY`).
   * ⏳ **Pendiente operativo**: crear `release-key.properties` con el keystore `.jks` corporativo y `secrets.properties` con la clave `DEVICE_TELEMETRY_API_KEY` productiva de `svcoinv` para emitir el `app-release.apk` firmado.
3. ~~**Evaluar telemetría de dispositivo adicional (opcional)**~~ ✅ **(Completado en Fase 5.11 — 09/Dic/2026)**:
   * Implementado de extremo a extremo: `AndroidDeviceHealthProvider` captura `bateriaNivel`, `bateriaCargando` y `redTipo` (junto con `precisionMetros`, `gpsProveedor` e `isMock`), `inventory-node` los sanitiza y persiste mediante la migración `1783600000000-AddTelemetryDeviceDiagnostics.ts` *(ejecutar `pnpm run migration:run` en local/`svcoinv`)*, y `inventory-angular` los muestra en la ficha del activo y bandeja de controversias.
4. **Regresión física en POS / Android 11–17** — ✅ **Certificado en Smartphone Android (09/Dic/2026)** / ⏳ **Pendiente en POS Ciontek CS30 / Topwise T6D**:
   * ✅ Verificado en vivo en Xiaomi `M2006C3MG` (`1528-003000`): permiso `"Permitir todo el tiempo"` + `"Sin restricciones"` de batería en MIUI, latido `CONFORME` (`0.10 km`), métricas `precision_metros: 10.83–10.92 m`, `gps_proveedor: fused`, `bateria_nivel: 51–53%`, `red_tipo: CELULAR` y cierre automático `AUTO_NORMALIZADA` tras controversia abierta.
   * ⏳ Repetir validación en terminales POS Android 11+ al desplegar en campo.
5. ~~**Reforma White-Label (deuda técnica registrada)**~~ ✅ **(Completado en Fase 5.14 — 09/Dic/2026)**:
   * Refactorizado el agente con tokens semánticos (`brand_*`, `img_brand_logo`, `ic_launcher_brand`, `bg_button_primary`) y `flavorDimensions += "brand"` (`flm` y `generic`):
     * **`flm`**: mantiene intacta la identidad de Flota La Macarena (`3.6 MB` en release, `18 MB` debug).
     * **`generic`**: compilación limpia sin logotipos ni cadenas de Flota La Macarena (`3.4 MB` en release con R8, configurable vía `secrets.properties`).
   * Verificados `25/25` tests unitarios en ambos flavors (`testFlmDebugUnitTest` y `testGenericDebugUnitTest`).
6. ~~**Simplificación UX, Lector QR y soporte DayNight en Panel de Gestión (Fase 5.16 — 09/Dic/2026)**~~ ✅:
   * Retirado `etApiKey` de la interfaz, movida la URL del servidor a `"Opciones avanzadas"` colapsables, renombrada la sección a **`Ingreso de Ticket`** con pastilla **`Vigencia: 10 min`**, botón **`Leer código QR`** (`QrScannerActivity` offline sin Play Services) + campo **`Código ENR-...`** con autocompletado de QR JSON y pegado rápido, credencial simplificada a **`Credencial: Token activo`**, paleta adaptativa **blanco limpio / modo oscuro** (`values` + `values-night`) y preservación de `tokenPrefix` (`31/31` tests en `flm` y `generic`).
7. **Desvinculación sincronizada con notificación y orden Tab del Login (Fase 5.17 — 10/Dic/2026)** — ✅ **Certificado en Móvil y Backend (`ADR-011`)**:
   * `UnenrollDeviceUseCase` emite latido inmediato `DISPOSITIVO_DESVINCULADO` y llama a `POST /api/telemetry/devices/unenroll` (`786f09c` en `cross_Inventory`); si el token fue revocado desde web (`401`), `SendHeartbeatUseCase` limpia el estado local.
   * Reorganizado `activity_main.xml`: botón **`INGRESAR`** inmediatamente debajo de **Contraseña** (y `¿Olvidó su contraseña?` debajo de **`INGRESAR`**) con salto directo `Tab` / `Enter`.
8. ~~**Auditoría y Nivelación Corporativa (Fase 5.18 — 10/Dic/2026)**~~ ✅ **Completado (`40/40` tests en `flm` y `generic`)**:
   * **0 monolitos**: `MainActivity.kt` reducida a `248` líneas (`AdminConfigDialogController.kt` `401` líneas, `PermissionFlowCoordinator.kt` `162` líneas).
   * **Zero-Secrets & Fail-Closed**: `DeviceConfig.DEFAULT_API_KEY = ""`, sin fallback en texto plano en `SecureConfigRepository.kt`, anti-SSRF en `ServerUrlValidator.kt` (`requireHttps = true`), cero tipos `Any` en `HttpTelemetryGateway.kt` y actualización integral de `GUIA_QA_PRUEBAS.md` + `PLAN_ARQUITECTURA.md`.
9. ~~**Autoridad Única Online, Modo Diagnóstico Offline y Recuperación por Token Revocado (Fase 5.19 — 10–11/Dic/2026)**~~ ✅ **Completado (`42/42` tests en `flm` y `generic`)**:
   * En equipos ya enrolados con conexión (`HTTP 401` por clave TI inválida), la clave del portal web es la única autoridad (sin bypass local).
   * Si el `401` proviene de que el **token `dtv1.` fue revocado desde el portal web** (`AdminAuthResult.DeviceTokenRevoked`), la app limpia el estado enrolado local automáticamente y acepta la clave local de aprovisionamiento para permitir re-enrolar por QR sin bloqueo del terminal.
   * En equipos enrolados sin red, la clave de respaldo entra exclusivamente en **Modo Diagnóstico (Solo Lectura)** (`isReadOnlyOffline = true`), bloqueando edición de intervalo, opciones avanzadas, renovación de ticket y desvinculación.



