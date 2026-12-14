# 📋 Guía de Uso, Instalación y Matriz QA Viva — Agente de Telemetría Móvil
**Ecosistema de Monitoreo de Activos y Geocercas — Nivelado a Estándar Corporativo (Fase 5.18)**

Esta guía describe cómo instalar, operar, diagnosticar y certificar en QA el Agente Móvil de Telemetría tanto en terminales POS (**Ciontek CS30**, **Topwise T6D**) como en smartphones corporativos (**Android 10 a Android 17**), en sus variantes **`flm`** (*Servicios FLM*) y **`generic`** (*White-Label*).

---

## 🎯 1. Resumen Ejecutivo y Seguridad por Defecto

El **Agente de Telemetría** es una aplicación nativa Kotlin ultra-ligera (~3.6 MB `generic` / ~3.9 MB `flm` en `release` R8, `< 25 MB` RAM) que opera en segundo plano mediante `WorkManager`.
* **Misión**: Reportar periódicamente (por defecto cada **60 min**, rango `15–480` min) ubicación, IP y estado de salud del dispositivo hacia `inventory-node` (`ADR-009` con compactación de snapshots `CONFORME`).
* **Zero-Secrets (ADR-010)**: Sin API Keys compartidas en código fuente ni `.apk`; vinculación en 2 fases mediante ticket temporal (**QR / `ENR-...`**, TTL 10 min) canjeado por token criptográfico individual (`dtv1.`) cifrado en hardware (`Android Keystore`, Fail-Closed sin fallback en texto plano).
* **Anti-Sabotaje & Auditoría (ADR-011)**: Detecta `PERMISOS_UBICACION_REVOCADOS`, `GPS_DESACTIVADO`, `MOCK_LOCATION_DETECTED` y emite latido + revocación remota al desvincular (`DISPOSITIVO_DESVINCULADO`).

---

## 📲 2. Variantes del Instalador `.apk`

* **Piloto / Laboratorio (`debug`)**: [`ServiciosFLM.apk`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/ServiciosFLM.apk) (copia de `app-flm-debug.apk`; acepta túnel USB `http://localhost:3000` o LAN Wi-Fi).
* **Producción (`release` R8)**: `app/build/outputs/apk/flm/release/app-flm-release.apk` (`REQUIRE_HTTPS=true`, anti-SSRF que rechaza hosts locales/privados, certificado raíz de sistema estricto y firma `.jks`).

### Comandos Rápidos USB (`adb` + `scrcpy`)
```bash
# Verificar teléfono conectado
adb devices -l

# Instalar conservando sesión/permisos
adb install -r ServiciosFLM.apk

# Abrir túneles inversos para pruebas con servidor local
adb reverse tcp:3000 tcp:3000
adb reverse tcp:4200 tcp:4200

# Proyección en monitor (60 FPS, mouse + teclado)
scrcpy
```

---

## ⚙️ 3. Flujo de Acceso y Vinculación por QR (`Servicios FLM`)

```text
┌───────────────────────────────────────────────┐
│              [ LOGO CORPORATIVO ]             │
│               FLOTA LA MACARENA               │
│          Servicios Operativos y Soporte       │
│                                               │
│  👤 [ Usuario                               ] │
│  🔒 [ Contraseña                            ] │
│                                               │
│               [ ➔ INGRESAR ]                  │
│                                               │
│           ¿Olvidó su contraseña?              │
│          v1.0.0 - Flota La Macarena S.A.      │
└───────────────────────────────────────────────┘
```

1. **Navegación**: tras escribir usuario y contraseña, **`Tab`** salta directo a **`INGRESAR`** y **`Enter`** envía el formulario.
2. **Validación**: en equipos ya enrolados (`dtv1.`) consulta `POST /api/telemetry/admin-auth` sin fallback local si responde `401` (con bloqueo remoto `429`); sin conectividad en equipo enrolado abre solo en **Modo Diagnóstico (Solo Lectura)**, y en equipo nuevo sin vincular permite el acceso inicial para leer el QR.
3. **Gestión de Dispositivo (`DayNight` Blanco Limpio / Modo Oscuro)**:
   * Generar ticket temporal (**`Vigencia: 10 min`**) en el portal web (`Catálogos ➔ Telemetría`).
   * En el móvil: tocar **`Leer código QR`** (completa automáticamente Placa, `Código ENR-...` y URL en segundo plano) o ingresar manualmente **Placa** + **`Código ENR-...`**.
   * Ajustar intervalo (`60` min) y tocar **`Vincular Dispositivo`** (opcionalmente expandir `▸ Opciones avanzadas` en `debug` para ajustar URL local).
   * Una vez vinculado, la tarjeta superior muestra **`● ENROLADO (Activo)`** y **`Credencial: Token activo`**.

---

## 🧪 4. Matriz QA Viva — Cobertura Automatizada y Física

### Nivel 1: Pruebas Unitarias JVM (Sin red / Sin BD)
Ejecución: `./gradlew test` (cubre flavors `flm` y `generic` — **42/42** casos automatizados).

| Suite | Casos | Qué Certifica | Estado |
| :--- | :---: | :--- | :---: |
| [`ValidateAdminPinUseCaseTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/ValidateAdminPinUseCaseTest.kt) | 10 | Auth remota `200`, rechazo `401` sin bypass local en enrolados, recuperación de token `dtv1.` revocado (`DeviceTokenRevoked`), modo diagnóstico solo lectura offline, lockout `3/300s`, HTTP `429`. | ✅ |
| [`SendHeartbeatUseCaseTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/SendHeartbeatUseCaseTest.kt) | 9 | Envío GPS + salud de dispositivo, sabotaje (`PERMISOS_UBICACION_REVOCADOS`, `GPS_DESACTIVADO`, `MOCK_LOCATION_DETECTED`), `sendAuditEvent`, auto-limpieza en `HTTP 401`. | ✅ |
| [`EnrollWithTicketUseCaseTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/EnrollWithTicketUseCaseTest.kt) | 5 | Canje de código corto `ENR-...`, parseo JSON QR, bloqueo `http://` y anti-SSRF IP privada en `release`, rechazo `410` sin alterar config previa. | ✅ |
| [`SaveDeviceConfigUseCaseTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/SaveDeviceConfigUseCaseTest.kt) | 5 | Validación de placa/URL, normalización a mayúsculas, preservación de `tokenPrefix` individual. | ✅ |
| [`UnenrollDeviceUseCaseTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/UnenrollDeviceUseCaseTest.kt) | 3 | Emisión de latido `DISPOSITIVO_DESVINCULADO`, revocación en `/devices/unenroll`, fallback `404`, bloqueo seguro sin red (`forceLocalOnly`). | ✅ |
| [`HttpTelemetryGatewayTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/infrastructure/HttpTelemetryGatewayTest.kt) | 7 | Resolución IP, serialización JSON tipada y escape seguro, parseo `Retry-After` (`429`), respuesta `dtv1.` y distinción `401` token revocado vs clave TI inválida. | ✅ |
| [`ServerUrlValidatorTest.kt`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/src/test/java/com/flotalamacarena/telemetry/application/ServerUrlValidatorTest.kt) | 3 | HTTPS obligatorio + anti-SSRF (`localhost`, `127.0.0.1`, `10/172.16/192.168`, `.local`) en `release`; HTTP permitido en `debug`. | ✅ |

### Nivel 2: Pruebas Físicas y de Campo (Dispositivo Real)

| ID Caso | Escenario | Evidencia / Estado |
| :--- | :--- | :--- |
| **QA-MOB-01** | Camuflaje login (`Tab` ➔ `INGRESAR`, `Enter` sin crash, bloqueo local 3 intentos / 300 s, diálogo mesa de ayuda). | ✅ Certificado en Xiaomi `M2006C3MG` (Android 10 / MIUI). |
| **QA-MOB-02** | Enrolamiento por código QR (`QrScannerActivity` offline) con autocompletado y emisión de token `dtv1.`. | ✅ Certificado en vivo (`1528-007885`). |
| **QA-MOB-03** | Latido `CONFORME` + diagnóstico real (`precisionMetros`, `gpsProveedor`, `bateriaNivel`, `bateriaCargando`, `redTipo`) + compactación `ADR-009`. | ✅ Certificado (`1528-003000`: `0.10 km`, `fused`, `51–53%`, `CELULAR`). |
| **QA-MOB-04** | Detección de sabotaje (`MOCK_LOCATION_DETECTED`, `GPS_DESACTIVADO`, `PERMISOS_UBICACION_REVOCADOS`) y auto-resolución `AUTO_NORMALIZADA`. | ✅ Certificado en smartphone. |
| **QA-MOB-05** | Desvinculación sincronizada (`ADR-011`): emisión de `DISPOSITIVO_DESVINCULADO` + revocación remota `/devices/unenroll` + limpieza en `HTTP 401`. | 🔄 Implementado en Fase 5.17; validar ciclo final E2E tras cierre de Fase 5.18. |
| **QA-MOB-06** | Regresión física en terminales POS **Ciontek CS30 / Topwise T6D** (Android 11+, arranque `BOOT_COMPLETED`, AOSP sin GMS, batería). | ⏳ Pendiente en despliegue piloto de taquilla. |

---

## 🛠️ 5. Comandos Útiles de Diagnóstico

```bash
# Logs filtrados del agente (en debug)
adb logcat -s TelemetryAgent TelemetryWorker BootReceiver HttpTelemetryGateway

# Forzar ejecución de WorkManager en debug
adb shell cmd jobscheduler run -f com.flotalamacarena.telemetry.debug 1
```
