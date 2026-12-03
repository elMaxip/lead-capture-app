# Captura Prospectos — Informe técnico de la app Android

| | |
|---|---|
| **Proyecto** | Captura Digital Móvil de Prospectos (THERIONLABS SpA, caso DSY1105, Duoc UC) |
| **Componente** | Cliente Android (este repositorio) |
| **Backend asociado** | `lead-capture-backend` (Go + PostgreSQL) |
| **Paquete** | `cl.therionlabs.captura` · versión 1.0 (`versionCode 1`) |
| **Plataforma** | `minSdk 26` (Android 8.0) · `targetSdk/compileSdk 37` |

---

## 1. Resumen

La app reemplaza las fichas de papel que se usan en ferias y eventos para registrar personas interesadas en cursos. El **Captador de terreno** llena un formulario que se valida mientras escribe. Cada registro se guarda primero en el teléfono, así que la app **funciona sin conexión**, y se **sincroniza en segundo plano** con el backend cuando hay red. El perfil **Administrativo** consulta desde la misma app el listado consolidado que guarda el servidor.

## 2. Actores y flujo principal

Después de iniciar sesión, la app muestra una pantalla distinta según el rol que devuelve el backend:

| Rol (`Rol`) | Pantalla inicial | Qué puede hacer |
|---|---|---|
| `CAPTADOR` | **Formulario** | Registrar prospectos, ver cuántos quedan pendientes de sincronizar, cerrar sesión |
| `ADMINISTRATIVO` | **Lista** | Consultar los prospectos consolidados en el servidor, refrescar, cerrar sesión |
| *(sin sesión)* | **Login** | Iniciar sesión |

La sesión se guarda en el dispositivo y se restaura al abrir la app. Si el servidor responde `401` con el token vigente, la sesión se borra y `AppNavHost` vuelve al Login.

## 3. Arquitectura

La app usa **MVVM** con una sola Activity, Jetpack Compose e inyección de dependencias con Hilt.

```mermaid
flowchart LR
    subgraph UI["Capa UI (Compose)"]
        S[Screen] -->|acciones| VM[ViewModel]
        VM -->|UiState vía StateFlow| S
    end
    subgraph Data["Capa de datos"]
        R[Repository]
        DAO[Room DAO]
        API[Retrofit ApiService]
        SM[SessionManager]
    end
    VM --> R
    R --> DAO
    R --> API
    W[SyncWorker · WorkManager] --> R
    API -->|HTTP + Bearer| BE[(Backend Go)]
    DAO --> DB[(SQLite captura.db)]
```

### 3.1 Estructura de paquetes

```
cl.therionlabs.captura
├── data
│   ├── local        Room: AppDatabase, entidades (prospectos, areas, cursos) y DAOs
│   ├── network      ConnectivityObserver (estado de red como Flow)
│   ├── remote       ApiService, AuthInterceptor y DTOs
│   ├── repository   AuthRepository, CatalogoRepository, ProspectoRepository
│   ├── session      SessionManager (sesión persistida)
│   └── sync         SyncScheduler y SyncWorker
├── di               Módulos Hilt (base de datos y red)
├── domain
│   ├── model        Enums: NivelEducativo, Modalidad, CanalContacto, Rol, EstadoSync
│   └── validation   ProspectoValidator (Kotlin puro)
├── ui
│   ├── components   Componentes reutilizables (banner offline, selectores, resumen)
│   ├── formulario   Pantalla de captura
│   ├── lista        Listado consolidado (administrativo)
│   ├── login        Inicio de sesión
│   ├── navigation   Rutas tipadas y NavHost
│   └── theme        Tema Material 3
└── util             Haptics
```

### 3.2 Gestión de estado

- Cada pantalla expone un `UiState` inmutable en un `StateFlow`, que la UI lee con `collectAsStateWithLifecycle`.
- Los eventos que ocurren una sola vez (guardado, error de validación, dataset cargado) viajan por un `Channel` y se muestran como `Snackbar`.
- El estado de red (`ConnectivityObserver.conectado`) se combina con el estado de cada pantalla para mostrar el banner sin conexión.

## 4. Stack tecnológico

| Área | Tecnología |
|---|---|
| Lenguaje | Kotlin 2.4 (JVM 17) |
| UI | Jetpack Compose, Material 3 (BOM 2026.09), Material Icons Extended |
| Navegación | Navigation Compose 2.10 con rutas `@Serializable` |
| DI | Hilt 2.60 (+ `hilt-work`, `hilt-navigation-compose`) |
| Persistencia local | Room 2.8 (KSP) |
| Red | Retrofit 3, OkHttp 5, kotlinx.serialization |
| Trabajo en segundo plano | WorkManager 2.12 |
| Pruebas | JUnit 4, MockK, Robolectric, kotlinx-coroutines-test, MockWebServer, work-testing |
| Build | AGP 9.4, Gradle Kotlin DSL, catálogo de versiones en `gradle/libs.versions.toml` |

## 5. Modelo de datos local

Base de datos Room `captura.db` (versión 1):

| Tabla | Contenido | Notas |
|---|---|---|
| `prospectos` | `id` (UUID), `nombre`, `email`, `telefono`, `nivelEducativo`, `cursoId`, `modalidad`, `canalContacto`, `observaciones`, `capturadoEn` (epoch ms), `estado` | Índices en `estado` y `capturadoEn` |
| `areas` | `id`, `nombre` | Catálogo de áreas formativas |
| `cursos` | `id`, `areaId`, `nombre` | Cursos de cada área |

- **Catálogo inicial:** cuando se crea la base de datos se carga desde `assets/catalogo.json` (callback `SembrarCatalogo`), así que el formulario funciona aunque la app nunca se haya conectado. Cada sincronización lo reemplaza por el catálogo del servidor.
- **ID en el cliente:** cada prospecto recibe un UUID al guardarse. Por eso el envío es idempotente: si se reenvía un registro, el servidor no lo duplica.
- **Teléfono:** se capturan 8 dígitos y se guarda con el prefijo `+569`.

## 6. Reglas de validación

Definidas en `domain/validation/ProspectoValidator.kt`. Los errores aparecen en tiempo real en el `supportingText` de cada campo, a partir del momento en que el usuario lo toca. Al pulsar guardar se marcan todos los campos y el foco salta al primer campo con error.

| Campo | Regla | Mensaje |
|---|---|---|
| Nombre | Obligatorio, de 2 a 100 caracteres (sin contar espacios al inicio y al final) | "Ingresa el nombre" / "Mínimo 2 caracteres" / "Máximo 100 caracteres" |
| Correo | Formato válido, máximo 150 caracteres | "Correo inválido" |
| Teléfono | Exactamente 8 dígitos; la entrada descarta lo que no sea número | "Debe tener 8 dígitos" |
| Nivel educativo, área, curso, modalidad, canal | Selección obligatoria | "Selecciona una opción" |
| Observaciones | Opcional, máximo 500 caracteres | "Máximo 500 caracteres" |

## 7. Integración con el backend

URL base: `BuildConfig.API_BASE_URL` (ver §10.1). `AuthInterceptor` agrega `Authorization: Bearer <token>` a todas las peticiones cuando hay sesión.

| Método | Ruta | Uso |
|---|---|---|
| `POST` | `/api/auth/login` | Inicia sesión; devuelve `token` y `usuario { username, nombre, rol }` |
| `POST` | `/api/auth/logout` | Invalida el token (se llama sin bloquear la UI; si falla, se ignora) |
| `GET` | `/api/catalogo` | Áreas y cursos vigentes |
| `POST` | `/api/prospectos/sync` | Envía un lote de prospectos; responde `sincronizados[]` y `rechazados[]` |
| `GET` | `/api/prospectos` | Listado consolidado (con nombres de curso y área) para el administrativo |

Timeouts de OkHttp: 15 s de conexión, 30 s de lectura y 30 s de escritura.

## 8. Funcionamiento sin conexión y sincronización

```mermaid
sequenceDiagram
    participant U as Captador
    participant App as App (Room)
    participant WM as WorkManager
    participant BE as Backend
    U->>App: Guarda prospecto
    App->>App: Inserta con estado PENDIENTE
    App->>WM: SyncScheduler.programar()
    Note over WM: Espera hasta que haya red (NetworkType.CONNECTED)
    WM->>BE: GET /api/catalogo (si falla, sigue)
    loop Lotes de 50
        WM->>BE: POST /api/prospectos/sync
        BE-->>WM: sincronizados[], rechazados[]
        WM->>App: Marca SINCRONIZADO los IDs aceptados
    end
```

**Cuándo se programa la sincronización:** al iniciar la app, al iniciar sesión como captador, al guardar un prospecto, al cargar el dataset de prueba y al conceder el permiso de red local. Es un trabajo único (`sync_prospectos`, política `APPEND_OR_REPLACE`), así que no se ejecutan sincronizaciones en paralelo.

**Qué pasa ante cada resultado:**

| Situación | Resultado del worker |
|---|---|
| No hay sesión o el rol no es `CAPTADOR` | `success` (no hace nada) |
| Lote aceptado | IDs marcados `SINCRONIZADO` |
| Registros en `rechazados` | Siguen `PENDIENTE`; en el log solo se registra la cantidad |
| Error de red (`IOException`) o HTTP 5xx | `retry` con backoff exponencial (base de 15 s) |
| HTTP 4xx | `failure`; los registros siguen pendientes hasta la próxima vez que se programe |

**Indicadores en la UI:** banner "Sin conexión" (`AnimatedVisibility`) y un resumen con la cantidad de pendientes, o "todo sincronizado", que cambia con `AnimatedContent`.

## 9. Cumplimiento de requisitos mínimos

| Requisito | Implementación |
|---|---|
| Material 3 | `ui/theme` (claro/oscuro, colores dinámicos en Android 12+), `Scaffold`, `TopAppBar`, `OutlinedTextField`, `ExposedDropdownMenuBox`, `SegmentedButton`, `Card`, `Snackbar` |
| Formularios validados | `ProspectoValidator` (Kotlin puro y probado); errores en tiempo real |
| MVVM | `Screen` → `ViewModel` (Hilt) → `Repository` → `Dao` / `ApiService` |
| Navegación | `ui/navigation`: `Login`, `Formulario`, `Lista` con rutas `@Serializable`; el destino depende del rol |
| Gestión de estado | `UiState` inmutable en `StateFlow`; eventos únicos por `Channel` |
| Almacenamiento local | Room (`prospectos`, `areas`, `cursos`) y `SharedPreferences` para la sesión |
| Recursos nativos | `ConnectivityManager.NetworkCallback` (estado de red), vibración (`util/Haptics.kt`), permiso `ACCESS_LOCAL_NETWORK` |
| Animaciones | Transiciones de navegación con deslizamiento y fundido (350 ms), `AnimatedVisibility`, `AnimatedContent`, `animateItem()`, `animateContentSize()` |

## 10. Configuración y ejecución

### 10.1 URL del backend

`BuildConfig.API_BASE_URL` se toma del primer lugar donde esté definida:

1. `API_BASE_URL` en `local.properties`
2. `API_BASE_URL` en `gradle.properties`
3. Valor por defecto: `http://10.0.2.2:8081/` (el `localhost` del PC visto desde el emulador)

En un **teléfono físico** hay que usar la IP del PC en la red local (por ejemplo `API_BASE_URL=http://192.168.1.23:8081/`). Esa IP también debe estar en `app/src/main/res/xml/network_security_config.xml`, que solo permite HTTP sin cifrar hacia los hosts del prototipo.

> **Android 17 o superior:** para conectarse a IPs privadas (10.0.2.2 o la LAN) el sistema exige el permiso `ACCESS_LOCAL_NETWORK`. La app lo pide al abrirse ("dispositivos cercanos"). Si el usuario lo rechaza, los registros se guardan igual, pero quedan pendientes hasta que lo conceda.

### 10.2 Puesta en marcha

1. Levantar el backend (repositorio `lead-capture-backend`):
   ```bash
   docker compose --profile api up -d --build
   ```
2. Abrir el proyecto en Android Studio y ejecutar la configuración `app`, o bien:
   ```bash
   ./gradlew installDebug
   ```
3. Iniciar sesión con un usuario captador o administrativo del backend.

### 10.3 Dataset ficticio (solo debug)

En la build debug, el formulario muestra en la barra superior un ícono de matraz ("Cargar dataset ficticio"). Al pulsarlo se insertan como **Pendiente**, con UUID nuevos, los 12 registros de `app/src/debug/assets/prospectos_ficticios.json`, y se programa la sincronización. En la build release no existen ni el archivo ni el botón.

### 10.4 Prueba manual del modo sin conexión

1. Activar el modo avión.
2. Guardar prospectos o cargar el dataset: aparece el banner y el contador de pendientes sube.
3. Desactivar el modo avión: el contador baja a cero sin hacer nada más.
4. Comprobar los datos en el servidor con `GET http://localhost:8081/api/prospectos` (con token) o entrando como administrativo.

## 11. Pruebas automatizadas

```bash
./gradlew test
```

Son pruebas unitarias de JVM; las que necesitan el framework de Android corren con Robolectric (`app/src/test`).

| Capa | Clases probadas |
|---|---|
| Dominio | `ProspectoValidator` |
| Datos locales | `ProspectoDao`, `CatalogoDao` (Room en memoria) |
| Red | `AuthInterceptor`, mapeo de `ProspectoDto` |
| Repositorios | `AuthRepository`, `CatalogoRepository`, `ProspectoRepository` |
| Sesión | `SessionManager` |
| Sincronización | `SyncScheduler`, `SyncWorker` (reintentos, fallos, lotes) |
| UI (ViewModels) | `LoginViewModel`, `FormularioViewModel`, `FormularioUiState`, `ListaViewModel` |

## 12. Build release firmado

1. Generar el keystore (una sola vez):
   ```bash
   keytool -genkeypair -v -keystore captura-release.jks -alias captura -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Crear `keystore.properties` en la raíz del proyecto:
   ```properties
   storeFile=captura-release.jks
   storePassword=...
   keyAlias=captura
   keyPassword=...
   ```
   `.gitignore` excluye `keystore.properties`, `*.jks` y `*.keystore`, así que no se suben al repositorio.
3. Compilar:
   ```bash
   ./gradlew assembleRelease
   ```
   El APK queda en `app/build/outputs/apk/release/app-release.apk`, reducido y ofuscado con R8 (`isMinifyEnabled` e `isShrinkResources`).

## 13. Seguridad y privacidad (Ley 19.628 / 21.719)

- En desarrollo y pruebas solo se usan datos ficticios.
- `android:allowBackup="false"` y reglas de extracción que excluyen todos los dominios, tanto del respaldo en la nube como de la transferencia entre dispositivos.
- HTTP sin cifrar se permite solo hacia los hosts de `network_security_config.xml`; para el resto, `cleartextTrafficPermitted="false"`.
- El log HTTP existe solo en la build debug y en nivel `BASIC` (no registra cuerpos ni cabeceras).
- El worker registra cantidades en el log, nunca datos personales.
- Al cerrar sesión se borra la sesión local y se invalida el token en el servidor.

## 14. Limitaciones conocidas y trabajo futuro

| Tema | Estado actual | Mejora propuesta |
|---|---|---|
| Transporte | HTTP sin cifrar hacia el backend del prototipo | HTTPS con certificado válido en producción |
| Almacenamiento del token | `SharedPreferences` en modo privado | Cifrarlo con Android Keystore |
| Registros rechazados | Quedan `PENDIENTE` y se reenvían en cada sincronización | Guardar los errores del servidor y mostrarlos al captador |
| Esquema de base de datos | Versión 1, `exportSchema = false` | Exportar el esquema y definir migraciones antes de publicar |
| IPs permitidas | Fijas en `network_security_config.xml` | Configurarlas por variante de build |
