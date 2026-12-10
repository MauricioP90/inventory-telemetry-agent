# 📖 Manual de Usuario y Operaciones — Agente de Telemetría Móvil
> **Sistema de Telemetría, Geocercas y Monitoreo de Activos**  
> *Autor: Mauricio Parra | Versión: 1.0.0 | Plataforma: Android 11+ a Android 17*

---

## 📌 1. Introducción y Propósito

El **Agente de Telemetría Móvil** es un servicio de software en segundo plano diseñado para ejecutarse de manera autónoma en terminales POS (**Ciontek CS30**, **Topwise T6D**) y dispositivos móviles corporativos.

Su función es transmitir de forma periódica y silenciosa la ubicación geográfica y el estado de conectividad del dispositivo al sistema central de inventario, permitiendo:
1. **Auditoría de Geocercas**: Validar que cada terminal opere dentro de la agencia o sede autorizada.
2. **Detección Activa de Sabotaje**: Alertar inmediatamente a TI por WhatsApp y correo si alguien intenta revocar permisos de ubicación, apagar el GPS o suplantar coordenadas.
3. **Seguridad y Camuflaje Visual**: La aplicación se presenta bajo la identidad **`Servicios FLM`** para evitar manipulaciones de operarios no autorizados.

```mermaid
flowchart LR
    A["📱 Dispositivo Móvil / POS<br>(Servicios FLM)"] -->|"Latido GPS periódico<br>(POST /heartbeat)"| B["🖥️ Backend Central<br>(inventory-node)"]
    B -->|"Validación de Sede<br>vs Coordenadas"| C{"¿Dentro de<br>Geocerca?"}
    C -->|"✅ SÍ"| D["Registro en BD<br>(Estado: DENTRO_GEOCERCA)"]
    C -->|"🚨 NO / Sabotaje"| E["Disparo de Alertas<br>WhatsApp (Wasapi) + Correo"]
```

---

## 📦 2. Ubicación del Instalador (`.apk`) para Descarga y Compartir

El instalador compilado listo para usar se encuentra en las siguientes ubicaciones:

### En este Computador:
* **Acceso Directo (Raíz del Proyecto)**:  
  📁 [`/home/tecnologia17/desarrollo/inventory-telemetry-agent/ServiciosFLM.apk`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/ServiciosFLM.apk) *(24 MB — compilación debug lista para pruebas piloto en campo)*
* **Ruta de Compilación Gradle**:  
  📁 [`app/build/outputs/apk/flm/debug/app-flm-debug.apk`](file:///home/tecnologia17/desarrollo/inventory-telemetry-agent/app/build/outputs/apk/flm/debug/app-flm-debug.apk) *(variantes `release` livianas con R8 de **3.9 MB** `flm` y **3.6 MB** `generic` en `app/build/outputs/apk/*/release/`, requieren firma `.jks` en `release-key.properties` para instalar en producción)*

### En el Celular de Prueba:
* **Carpeta Descargas**:  
  📁 `/sdcard/Download/ServiciosFLM.apk`  
  *(Puedes abrirlo con el Administrador de Archivos de tu teléfono, o compartirlo directamente por WhatsApp, Telegram, Google Drive o correo a otros técnicos).*

---

## 🔨 3. Cómo Compilar la Aplicación Tú Mismo

Si realizas cambios en el código o deseas generar una nueva versión desde la consola:

### Paso 1: Abrir la terminal en el proyecto
```bash
cd /home/tecnologia17/desarrollo/inventory-telemetry-agent
```

### Paso 2: Ejecutar la compilación
El proyecto soporta múltiples marcas (*Product Flavors*: `flm` para Flota La Macarena y `generic` como base White-Label):

* **Versión de Desarrollo / Pruebas (Flota La Macarena Debug)**:
  ```bash
  ./gradlew assembleFlmDebug
  ```
* **Versión Optimizada para Producción (Flota La Macarena Release)**:
  ```bash
  ./gradlew assembleFlmRelease
  ```
* **Versión Genérica White-Label (para otros proyectos/empresas)**:
  ```bash
  ./gradlew assembleGenericRelease
  ```

### Paso 3: Copiar y desplegar el nuevo APK
Una vez compilado, copia el binario a la raíz y al celular conectado con un solo comando:
```bash
# Copiar a la raíz del proyecto (ejemplo flavor flm debug)
cp app/build/outputs/apk/flm/debug/app-flm-debug.apk ServiciosFLM.apk

# Instalar directamente en el celular conectado por USB
adb install -r ServiciosFLM.apk

# Guardar una copia en la carpeta Descargas del celular
adb push ServiciosFLM.apk /sdcard/Download/ServiciosFLM.apk
```

---

## ⚙️ 4. Guía de Instalación y Enrolamiento en Terminales

El proceso de enrolamiento se realiza **una sola vez** al entregar el equipo a la taquilla o sede:

### Paso 1: Instalar el APK
* Abre el archivo `ServiciosFLM.apk` en el dispositivo y presiona **Instalar** (o actualiza si ya existía una versión previa).

### Paso 2: Abrir la App Camuflada
* En el menú de aplicaciones del equipo, abre el icono de **`Servicios FLM`**.
* Verás la pantalla corporativa oscura de inicio de sesión con el microbús institucional.

```text
┌───────────────────────────────────────────────┐
│              [ LOGO MICROBÚS ]                │
│               FLOTA LA MACARENA               │
│          Servicios Operativos y Soporte       │
│                                               │
│  👤 [ Usuario                               ] │
│  🔒 [ Contraseña                            ] │
│                                               │
│           ¿Olvidó su contraseña?              │
│                                               │
│               [ ➔ INGRESAR ]                  │
│                                               │
│          v1.0.0 - Flota La Macarena S.A.      │
└───────────────────────────────────────────────┘
```

### Paso 3: Desbloquear el Panel de Enrolamiento (Técnico de TI)
1. En el campo **Usuario**: escribe `admin` (o tu nombre).
2. En el campo **Contraseña**:
   * **Con conexión al servidor**: Escribe la contraseña activa del portal web (ej: `FLM#Admin2029`).
   * **Sin internet / Modo Fuera de Línea**: Escribe la llave maestra de emergencia (`FLM#Admin2026`).
3. Presiona **INGRESAR**.

> [!CAUTION]
> **Bloqueo de Seguridad**: Si se ingresa una contraseña incorrecta **3 veces consecutivas**, la app se bloqueará localmente por **5 minutos (300 segundos)** con un contador en pantalla. Adicionalmente, el servidor central limita a **5 intentos cada 15 minutos** (`HTTP 429`), mostrando el tiempo de espera cuando aplique.

### Paso 4: Vincular el Dispositivo mediante Ticket / Código QR
Antes de este paso, genera un ticket temporal (**Vigencia: 10 min**) en el portal web (**`Catálogos ➔ Telemetría ➔ Enrolar / Rotar Dispositivo`**).

En la ventana **Gestión de Dispositivo** que se abrirá en el celular o POS:
1. **Opción rápida con cámara (Recomendada)**:
   * Toca el botón **`Leer código QR`** (otorga permiso de **Cámara** si Android lo solicita) y apunta al QR en pantalla del portal web.
   * La app completará automáticamente la **Placa / Serial del Activo**, el **`Código ENR-...`** y la dirección del servidor sin exponer claves ni JSON en pantalla.
2. **Opción manual (equipos sin cámara o ingreso por teclado)**:
   * Digita la **Placa / Serial del Activo** exacta del inventario (ej: `1528-007885` o `1528-003000`).
   * En la tarjeta **`Ingreso de Ticket`**, escribe el **`Código ENR-...`** (o usa el icono de portapapeles para pegarlo).
3. **Intervalo de reporte**: `60` minutos por defecto (recomendado; configurable entre `15` y `480` minutos).
4. *(Solo pruebas locales o servidores personalizados)*: toca **`▸ Opciones avanzadas (URL del servidor)`** para ajustar el destino:
   * Pruebas locales por USB (`adb reverse`): `http://localhost:3000`
   * Red local Wi-Fi: `http://192.168.1.X:3000`
   * Servidor de Producción: `https://inventario.flotalamacarena.com`
5. Presiona **`Vincular Dispositivo`**. Al completar, la tarjeta superior confirmará **`● ENROLADO (Activo)`** y **`Credencial: Token activo`**.

> [!TIP]
> Si posteriormente necesitas ajustar solo la frecuencia de reporte, abre el panel TI, cambia el intervalo y toca **`Guardar Configuración`**. Para reasignar el equipo o emitir nueva credencial usa **`Renovar vínculo con nuevo Ticket`** o **`Desvincular este dispositivo`**.

### Paso 5: Conceder los Permisos del Sistema Operativo
Tras vincular el equipo, la aplicación te solicitará los permisos necesarios en Android:
1. **Permiso de Ubicación**:
   * Selecciona **"Mientras la app esté en uso"**, y cuando el sistema abra la configuración de Android, cambia la opción a:  
     👉 **"Permitir todo el tiempo"** (*Allow all the time*).  
     *(Esto permite que el equipo reporte incluso con la pantalla apagada o en el bolsillo).*
2. **Exención de Optimización de Batería**:
   * Presiona **Permitir** en el cuadro de diálogo para evitar que Android congele el proceso al entrar en reposo.
   * **En dispositivos Xiaomi / MIUI (Uso de batería)**: cuando se abra la pantalla de *Ahorro de batería*, selecciona la primera opción:  
     👉 **"Sin restricciones"** (*El economizador de batería no restringe la actividad de las aplicaciones*).

### Paso 6: Evitar Hibernación y Revocación Automática de Permisos (Obligatorio en Android 11–17)
> [!IMPORTANT]
> Como la aplicación opera en segundo plano y el operario no abre manualmente la pantalla de login con frecuencia, Android 11+ y MIUI pueden hibernar la app tras un tiempo sin uso y **revocar automáticamente el permiso de GPS**, lo cual dispararía alertas de sabotaje (`PERMISOS_UBICACION_REVOCADOS`).

Antes de entregar el teléfono o terminal POS al usuario final:
1. Abre **Ajustes → Aplicaciones → Servicios FLM** (*Info. de la aplicación*).
2. Desactiva la casilla / interruptor:  
   👉 **"Pausar la actividad de la aplicación si no se utiliza"** *(en algunos equipos aparece como **"Eliminar permisos si no se usa la app"** o dentro de **Permisos** / **Aplicaciones sin uso**)*.
3. *(En Xiaomi / MIUI / POS con ahorro agresivo)*: si está disponible en la misma ficha, activa **Inicio automático** (*Autostart*) para garantizar la reactivación inmediata tras cualquier reinicio.

---

## 🔑 5. Gestión y Jerarquía de Contraseñas (Autoridad Única Online)

| Escenario | Clave a Utilizar | Dónde se Administra | Comportamiento |
| :--- | :--- | :--- | :--- |
| **🆕 Equipo Nuevo (Sin Vincular)** | Clave local de aprovisionamiento (`FLM#Admin2026` o la definida en `secrets.properties`) | Hash SHA-256 + Salt embebido al compilar | Habilita abrir la cámara para leer el QR oficial emitido desde Keycloak (`telemetry:enroll`). |
| **🌐 Equipo Enrolado Con Red** | **Únicamente clave del Portal Web** (ej. `FLM#Admin2029`) | Portal Web (`Catálogos -> Telemetría`) | La app valida contra `inventory-node` sin bypass local: rotación inmediata en toda la flota con **control total** (editar, renovar o desvincular). |
| **📴 Equipo Enrolado Sin Red** | Clave de respaldo local (`FLM#Admin2026` / `secrets.properties`) | Hash SHA-256 + Salt local | Abre el panel únicamente en **Modo Diagnóstico (Solo Lectura)**: permite ver coordenadas, estado y probar latido, bloqueando cambios o desvinculación para evitar sabotaje en Modo Avión. |

---

## 🛡️ 6. Protocolo Ante Intentos de Sabotaje

Si un usuario en taquilla intenta burlar la aplicación:
* **Si apagan el GPS en la barra de Android**: La app lo detecta al instante y transmite un latido con alerta: `GPS_DESACTIVADO`.
* **Si retiran los permisos en Ajustes**: La app transmite de inmediato: `PERMISOS_UBICACION_REVOCADOS`.
* **Si usan una app de Fake GPS**: La app transmite: `MOCK_LOCATION_DETECTED`.

En todos estos casos, la app aprovecha que los permisos de internet nunca pueden ser revocados para despachar la última ubicación conocida del equipo junto a su IP de red, detonando la alerta de WhatsApp y correo a la administración de TI.

---

## ❓ 7. Preguntas Frecuentes (FAQ)

### ¿Qué ve el operario de taquilla?
Solo ve una pantalla de inicio de sesión corporativa institucional (**`Servicios FLM`**). Si intenta inventar un usuario o clave, la app responde de manera realista: *"Usuario o contraseña incorrectos. Por favor verifique sus datos."* y el enlace inferior le indica contactar a la Mesa de Ayuda de TI.

### ¿Qué pasa si la terminal se apaga o se descarga la batería?
Al encenderse nuevamente, el demonio `BootReceiver` detecta el encendido del sistema y reactiva el monitoreo automático sin necesidad de que nadie abra la aplicación.

### ¿Se pierden los datos al actualizar la app?
**No.** Al instalar una nueva versión del `.apk`, Android reconoce la firma del paquete y actualiza el código conservando intacta la placa del activo, la URL del servidor y las credenciales guardadas.

---

*Manual elaborado para el equipo técnico y de operaciones de Flota La Macarena S.A.*  
*Autor intelectual: **Mauricio Parra***
