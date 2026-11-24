# Plan 3: ColmenIDE — conexión con Termux y el puente

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Primera versión de la app ColmenIDE. Guía la configuración de Termux,
instala y arranca el puente por sí sola, se conecta a él, y tiene una
pantalla **Puente** con un botón **Probar** para que el dueño compruebe en su
Galaxy que todo funciona.

**Architecture:** Módulo Android `:app` (Kotlin + Compose, una sola Activity).
La app incluye `puente.pyz` en sus assets. Con el intent `RUN_COMMAND` de
Termux ejecuta tres guiones de bash, cuyos datos van por la entrada estándar
(`EXTRA_STDIN`): instalar paquetes base, instalar el puente con su token, y
arrancarlo. Después se conecta por WebSocket a `127.0.0.1:48765` con OkHttp.
La lógica es Kotlin puro detrás de interfaces (`Termux`, `ClientePuente`), y
se prueba en la JVM; el cliente se prueba contra el `puente.pyz` real.

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.2, Gradle 9.9.2, Compose BOM 2026.11.01,
`activity-compose` 1.13.0, `lifecycle-viewmodel-compose` 2.11.1,
`kotlinx-coroutines-android` 1.11.0, `kotlinx-serialization-json` 1.13.0
(plugin `org.jetbrains.kotlin.plugin.serialization` 2.4.21), OkHttp 5.5.1,
JUnit 4.13.2, `kotlinx-coroutines-test` 1.11.0.

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`
(§3 restricciones y dispositivo, §6.1 configuración inicial, §6.3 puente, §7).
Protocolo del puente: `puente/README.md`.

## Global Constraints

- App: nombre visible **ColmenIDE**, `applicationId` y `namespace` `dev.colmenide.app`. minSdk 26, compileSdk 37.2 (`compileSdk { version = release(37) { minorApiLevel = 2 } }`), targetSdk 36. Interfaz en **español**, tema oscuro con la paleta de `marca/` (fondo `#22180C`, ámbar `#F5A800`, miel `#FFC53D`, crema `#FFF3D1`).
- Icono adaptable desde `marca/colmenide/`: primer plano, fondo `#22180C` y capa monocromática.
- Termux: paquete `com.termux`; servicio `com.termux.app.RunCommandService`; acción `com.termux.RUN_COMMAND`; extras `com.termux.RUN_COMMAND_PATH`, `_ARGUMENTS`, `_STDIN`, `_WORKDIR`, `_BACKGROUND`, `_COMMAND_LABEL`, `_PENDING_INTENT`. El resultado llega en el extra `result` (Bundle) con `stdout`, `stderr`, `exitCode`, `err`, `errmsg`. Permiso `com.termux.permission.RUN_COMMAND` (se pide en tiempo de ejecución). `PendingIntent` con `FLAG_ONE_SHOT | FLAG_MUTABLE` y un `requestCode` único por ejecución.
- Rutas en Termux: `$PREFIX/bin/bash` como ejecutable. Puente en `~/.puente/` (`puente.pyz`, `token`, `version`, `puente.log`). Puerto **48765**. Token: 32 bytes aleatorios en hexadecimal, guardado en las preferencias privadas de la app y en `~/.puente/token` con permisos 0600.
- Red: permiso `INTERNET` y `network_security_config` que solo permite tráfico sin cifrar a `127.0.0.1` y `localhost`.
- Sin dependencias GPL. La app no lee ni escribe el almacenamiento compartido.
- Todo texto para el usuario en español claro, sin jerga.

## Review Focus

1. **Termux sin abrir nunca, sin `allow-external-apps` o sin permiso**: la app no debe quedarse colgada esperando un resultado que no llegará. Todas las esperas de `RUN_COMMAND` tienen un límite de tiempo, y al agotarse se explica qué falta. Prueba `test_sin_resultado_da_tiempo_agotado_con_pista` (Tarea 4).
2. **El puente ya está en marcha (salida 3) o tiene otra versión**: arrancar dos veces no es un error, y una versión distinta se reinstala y reinicia. Pruebas `test_puerto_ocupado_cuenta_como_en_marcha` y `test_version_distinta_reinstala_y_reinicia` (Tarea 5).
3. **Token o datos con caracteres especiales al pasar por bash y la entrada estándar**: el guion de instalación no debe interpretar nada como código. Prueba `test_instalar_con_token_y_pyz_reales` (Tarea 2), que ejecuta el guion con bash de verdad.
4. **La app se cierra o gira durante la configuración**: se retoma en el paso correcto. Prueba `test_retoma_en_el_primer_paso_pendiente` (Tarea 6).
5. **La conexión se corta** (Android mata el puente, el teléfono se bloquea): el cliente lo detecta, avisa y vuelve a intentar. Prueba `test_cierre_del_servidor_cambia_estado_a_desconectado` (Tarea 3).

---

### Task 1: App ColmenIDE, icono y retirada de la prueba de editores

**Files:**
- Modify: `marca/colmenide.py` (añadir la salida de recursos Android)
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`
- Create: `app/src/main/res/drawable/ic_launcher_primer_plano.xml`, `app/src/main/res/drawable/ic_launcher_monocromo.xml`, `app/src/main/res/values/colors.xml` (`fondo_icono` = `#22180C`), `app/src/main/res/mipmap-anydpi/ic_launcher.xml`
- Create: `app/src/main/java/dev/colmenide/app/MainActivity.kt`, `app/src/main/java/dev/colmenide/app/ui/Tema.kt`
- Modify: `settings.gradle.kts` (`include(":app")`, quitar `:prueba-editores`), `gradle/libs.versions.toml` (versiones del Tech Stack)
- Delete: `prueba-editores/`, `scripts/copiar-gramaticas.sh` (vuelven en el plan 4 dentro de `:app`)
- Test: `marca/test_colmenide.py`

**Interfaces:**
- Produces: módulo `:app` que compila; `Tema(content)` con la paleta de la marca; `python3 marca/colmenide.py <dir> --android <res>` escribe los dos drawables vectoriales.

- [ ] **Step 1: Prueba que falla para la salida Android**

`marca/test_colmenide.py` (pytest, sin dependencias): ejecuta `colmenide.py` con `--android` en un directorio temporal y comprueba: (a) los dos XML se pueden analizar con `xml.etree`; (b) su raíz es `vector` con `android:viewportWidth="108"`; (c) el monocromo no usa `strokeWidth` (Android pinta los iconos temáticos solo por el relleno) y usa `android:fillType="evenOdd"`; (d) ningún punto del primer plano queda fuera del círculo de radio 33 centrado en (54, 54).

- [ ] **Step 2: Ejecutarla y ver que falla**

Run: `python3 -m pytest marca/test_colmenide.py -q` (o `puente/.venv/bin/pytest`)
Expected: FAIL (no existe `--android`)

- [ ] **Step 3: Implementar la salida Android en `colmenide.py`**

Mismo dibujo que `simbolo()`, escalado a 108 unidades. Primer plano: la celda como `path` crema, la `>` como `path` con trazo (`strokeWidth`, `strokeLineCap="round"`, `strokeLineJoin="round"`) y el cursor como `path` ámbar. Monocromo: un único `path` con `fillType="evenOdd"` formado por la celda, la `>` como polígono de 6 puntos (dos brazos de grosor fijo, sin puntas redondeadas) y el hexágono del cursor, para que la `>` y el cursor queden como huecos.

- [ ] **Step 4: Ejecutar y ver que pasa; generar los recursos**

Run: `python3 -m pytest marca/test_colmenide.py -q && python3 marca/colmenide.py marca/colmenide --android app/src/main/res/drawable`
Expected: PASS y los dos XML creados

- [ ] **Step 5: Crear el módulo `:app` y quitar `:prueba-editores`**

El manifiesto declara `INTERNET`, `com.termux.permission.RUN_COMMAND` y `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; `<queries><package android:name="com.termux"/></queries>`; `android:networkSecurityConfig`; `android:icon="@mipmap/ic_launcher"`. `mipmap-anydpi/ic_launcher.xml` es un `adaptive-icon` con `background` `@color/fondo_icono`, `foreground` y `monochrome`. `MainActivity` muestra por ahora "ColmenIDE" sobre el tema. Build release con `isMinifyEnabled = false` y firma de depuración, como la prueba de editores.

- [ ] **Step 6: Compilar**

Run: `./gradlew --max-workers=1 :app:assembleRelease`
Expected: `BUILD SUCCESSFUL`; `app/build/outputs/apk/release/app-release.apk` existe

- [ ] **Step 7: Commit**

```bash
git add -A marca app settings.gradle.kts gradle prueba-editores scripts
git commit -m "feat(app): esqueleto de ColmenIDE con icono adaptable; retira la prueba de editores"
```

---

### Task 2: El puente dentro de la app y los guiones de Termux

**Files:**
- Modify: `app/build.gradle.kts` (tarea `empaquetarPuente` antes de `preBuild`)
- Create: `app/src/main/java/dev/colmenide/app/termux/GuionesTermux.kt`
- Create: `app/src/main/java/dev/colmenide/app/puente/PuenteEmpaquetado.kt`
- Test: `app/src/test/java/dev/colmenide/app/termux/GuionesTermuxTest.kt`

**Interfaces:**
- Produces:
  - Tarea Gradle: ejecuta `python3 puente/tools/empaquetar.py --salida <build>/generated/puente/assets/puente/puente.pyz`, escribe `puente/version` con `puente.VERSION`, y añade ese directorio a los assets.
  - `class PuenteEmpaquetado(abrirAsset: (String) -> InputStream) { fun pyz(): ByteArray; fun version(): String }`
  - `object GuionesTermux` con:
    - `const val BASH = "\$PREFIX/bin/bash"`, `const val PUERTO = 48765`
    - `fun instalarPaquetesBase(): List<String>`: argumentos para bash (`listOf("-c", guion)`). Instala `python` y `git` sin preguntar: `export DEBIAN_FRONTEND=noninteractive; pkg update -y && pkg install -y -o Dpkg::Options::=--force-confold python git`.
    - `fun instalarPuente(version: String): List<String>`, más `fun entradaInstalar(token: String, pyz: ByteArray): String` (stdin: `token` en la primera línea y el pyz en base64 sin saltos en la segunda). El guion lee el token con `IFS= read -r`, decodifica el pyz con `base64 -d`, escribe con `umask 077` en temporales y los mueve a `~/.puente/{token,puente.pyz}`, escribe `~/.puente/version` e imprime `listo`. La versión pasa como argumento posicional (`bash -c guion colmenide <version>`), nunca dentro del texto del guion.
    - `fun arrancarPuente(): List<String>`: `exec python3 "$HOME/.puente/puente.pyz" --token-archivo "$HOME/.puente/token" --puerto 48765 >> "$HOME/.puente/puente.log" 2>&1`.
    - `fun detenerPuente(): List<String>`: `pkill -f "$HOME/.puente/puente.pyz"; true`.
    - `fun leerRegistroPuente(lineas: Int = 200): List<String>`: `tail -n <lineas> "$HOME/.puente/puente.log" 2>/dev/null; true`. Las líneas llegan como argumento posicional, no dentro del texto del guion.

- [ ] **Step 1: Pruebas que fallan**

Las pruebas ejecutan los guiones con el `bash` real de la máquina, con `HOME` apuntando a una carpeta temporal y un `python3` disponible:

```kotlin
@Test fun test_instalar_con_token_y_pyz_reales()      // stdin = entradaInstalar("a\"b$(rm -rf x)`c", pyz de prueba); salida "listo"; ~/.puente/token contiene el token exacto; permisos 0600; puente.pyz byte a byte igual; version == "0.1.0"
@Test fun test_instalar_es_idempotente()              // dos veces seguidas: mismo resultado, sin temporales sobrantes en ~/.puente
@Test fun test_arrancar_y_detener_puente_real()        // con el puente.pyz real (de la tarea Gradle o construido en la prueba): arrancar en segundo plano; conectar por TCP a 48765 en < 10 s; detenerPuente(); el puerto queda libre
@Test fun test_version_no_se_inyecta_en_el_guion()    // instalarPuente("1; touch pwned") no crea el archivo pwned
@Test fun test_paquetes_base_sin_preguntas()          // el guion contiene "-y", "DEBIAN_FRONTEND=noninteractive" y "python git"
```

Para `test_arrancar_y_detener_puente_real`, si el puerto 48765 está ocupado en la máquina de pruebas, la prueba usa otro con una propiedad `colmenide.puertoPruebas`. `arrancarPuente` acepta el puerto como parámetro opcional, con 48765 por defecto.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*GuionesTermuxTest*'`
Expected: FAIL (no compila: `GuionesTermux` no existe)

- [ ] **Step 3: Implementar `GuionesTermux`, `PuenteEmpaquetado` y la tarea Gradle**

- [ ] **Step 4: Ejecutar y ver que pasan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest && ./gradlew --max-workers=1 :app:assembleRelease && unzip -l app/build/outputs/apk/release/app-release.apk | grep -E 'assets/puente/(puente.pyz|version)'`
Expected: PASS, `BUILD SUCCESSFUL` y las dos líneas de assets

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): puente empaquetado en la app y guiones de Termux"
```

---

### Task 3: Cliente del puente (WebSocket)

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/puente/ClientePuente.kt`
- Create: `app/src/main/java/dev/colmenide/app/puente/Protocolo.kt`
- Test: `app/src/test/java/dev/colmenide/app/puente/ClientePuenteTest.kt` (contra el puente real)

**Interfaces:**
- Produces:
  - `sealed interface EstadoConexion { data object Desconectado; data object Conectando; data object Conectado; data class Error(val mensaje: String) }`
  - `class ErrorPuente(val codigo: String, mensaje: String) : Exception(mensaje)`
  - `data class Evento(val nombre: String, val params: JsonObject)`
  - `interface ClientePuente { val estado: StateFlow<EstadoConexion>; val eventos: SharedFlow<Evento>; suspend fun conectar(): Boolean; suspend fun llamar(metodo: String, params: JsonObject = JsonObject(emptyMap())): JsonObject; fun cerrar() }`
  - `class ClientePuenteOkHttp(puerto: Int, token: String, cliente: OkHttpClient = OkHttpClient()) : ClientePuente`. `conectar()` abre `ws://127.0.0.1:<puerto>` con la cabecera `Authorization: Bearer <token>`; devuelve `false` si falla el handshake (incluido 401), con `estado = Error` y un mensaje en español. `llamar` asigna ids crecientes, espera la respuesta con un límite de 30 s (`ErrorPuente("TIEMPO_AGOTADO", …)`), lanza `ErrorPuente` cuando llega `error`, y lanza `ErrorPuente("DESCONECTADO", …)` si la conexión se cierra mientras espera. Los eventos sin `id` van a `eventos` (`extraBufferCapacity = 256`).

- [ ] **Step 1: Pruebas que fallan**

Fixture: construye `puente.pyz` (desde `puente/tools/empaquetar.py`) y lo arranca con `python3` en un `HOME` temporal, un puerto libre y un token 0600. Lee la línea "escuchando en" y lo detiene en `@After`.

```kotlin
@Test fun test_info_devuelve_version()                     // llamar("puente.info")["version"] == "0.1.0"
@Test fun test_token_incorrecto_no_conecta()               // conectar() == false; estado es Error y su mensaje menciona el token
@Test fun test_error_remoto_lleva_codigo()                 // llamar("archivos.leer", {"ruta":"no-existe"}) lanza ErrorPuente con codigo "NO_EXISTE"
@Test fun test_llamadas_en_paralelo_no_se_mezclan()        // 20 llamadas concurrentes a puente.info y archivos.listar devuelven cada una su propio resultado
@Test fun test_eventos_llegan_por_el_flujo()               // archivos.vigilar + crear un archivo desde fuera → llega Evento("archivos.cambio")
@Test fun test_cierre_del_servidor_cambia_estado_a_desconectado() // detener el proceso → estado pasa a Desconectado en < 5 s; una llamada pendiente termina con DESCONECTADO
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*ClientePuenteTest*'`
Expected: FAIL (no compila)

- [ ] **Step 3: Implementar `Protocolo.kt` y `ClientePuenteOkHttp`**

Serialización con `kotlinx.serialization.json` (`JsonObject`), sin clases por método todavía.

- [ ] **Step 4: Ejecutar y ver que pasan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): cliente WebSocket del puente probado contra el puente real"
```

---

### Task 4: Ejecutar comandos en Termux

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/termux/Termux.kt` (interfaz y modelos)
- Create: `app/src/main/java/dev/colmenide/app/termux/TermuxAndroid.kt` (Intent, PendingIntent, receptor)
- Create: `app/src/main/java/dev/colmenide/app/termux/ReceptorResultados.kt` (BroadcastReceiver no exportado, registrado en el manifiesto)
- Test: `app/src/test/java/dev/colmenide/app/termux/EsperaResultadosTest.kt`

**Interfaces:**
- Produces:
  - `data class PeticionTermux(val argumentos: List<String>, val entrada: String? = null, val segundoPlano: Boolean = true, val etiqueta: String)`
  - `sealed interface ResultadoTermux { data class Terminado(val codigo: Int, val stdout: String, val stderr: String); data class FalloTermux(val err: Int, val mensaje: String); data object TiempoAgotado }`
  - `interface Termux { fun instalado(): Boolean; fun tienePermiso(): Boolean; suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux }`
  - `class EsperaResultados`: registro de ejecuciones pendientes (`nuevaEjecucion(): Int`, `entregar(id, valores: Map<String, Any?>)`, `suspend esperar(id, espera): ResultadoTermux`). Es Kotlin puro, para probarlo sin Android. `ReceptorResultados` extrae el Bundle `result` a un `Map` y llama a `entregar`.
  - `TermuxAndroid(contexto, espera: EsperaResultados)`. Construye el Intent con los extras de Global Constraints (ruta `GuionesTermux.BASH`) y lo envía con `startForegroundService` (API 26+). `FalloTermux` cuando `err != 0` (Termux lo usa para "allow-external-apps desactivado" y fallos parecidos).
  - `fun pista(resultado: ResultadoTermux): String`: texto en español para el usuario. Tiempo agotado → "Termux no respondió. Ábrelo una vez y comprueba que «allow-external-apps» está activado."; `FalloTermux` → incluye `mensaje`.

- [ ] **Step 1: Pruebas que fallan** (sobre `EsperaResultados` y `pista`)

```kotlin
@Test fun test_resultado_entregado_despierta_al_que_espera()     // entregar(id, {exitCode:0, stdout:"listo"}) → Terminado(0,"listo","")
@Test fun test_sin_resultado_da_tiempo_agotado_con_pista()       // esperar(id, 100.ms) → TiempoAgotado; pista menciona "allow-external-apps"
@Test fun test_err_distinto_de_cero_es_fallo_de_termux()         // {err:2, errmsg:"…"} → FalloTermux(2,"…")
@Test fun test_ids_unicos_y_resultado_de_otro_id_no_se_cruza()   // dos esperas; entregar al segundo no despierta al primero
@Test fun test_resultado_antes_de_esperar_no_se_pierde()         // entregar antes de esperar → esperar lo devuelve al momento
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*EsperaResultadosTest*'`
Expected: FAIL

- [ ] **Step 3: Implementar `Termux.kt`, `EsperaResultados`, `TermuxAndroid` y `ReceptorResultados`**

`requestCode` del PendingIntent = id de la ejecución. `FLAG_ONE_SHOT | FLAG_MUTABLE`. El Intent del PendingIntent es explícito, apunta a `ReceptorResultados` y lleva el id como extra.

- [ ] **Step 4: Ejecutar y ver que pasan; compilar**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest :app:assembleRelease`
Expected: PASS y `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): ejecución de comandos en Termux con resultado y tiempo límite"
```

---

### Task 5: Gestor del puente (instalar, arrancar, conectar, actualizar)

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/puente/GestorPuente.kt`
- Create: `app/src/main/java/dev/colmenide/app/Preferencias.kt` (token y estado de la configuración en `SharedPreferences` privadas)
- Test: `app/src/test/java/dev/colmenide/app/puente/GestorPuenteTest.kt` (con `Termux` y `ClientePuente` falsos)

**Interfaces:**
- Consumes: `Termux`, `PeticionTermux`, `ResultadoTermux`, `pista` (Tarea 4); `ClientePuente` (Tarea 3); `GuionesTermux`, `PuenteEmpaquetado` (Tarea 2).
- Produces:
  - `sealed interface EstadoPuente { data object SinComprobar; data class Trabajando(val paso: String); data class Listo(val version: String); data class Fallo(val mensaje: String, val pista: String) }`
  - `class GestorPuente(termux: Termux, empaquetado: PuenteEmpaquetado, fabrica: (token: String) -> ClientePuente, preferencias: Preferencias, registro: (String) -> Unit)`. Tiene `val estado: StateFlow<EstadoPuente>`, `suspend fun asegurar(): EstadoPuente`, `suspend fun reinstalar(): EstadoPuente` y `val cliente: ClientePuente?`.
  - `asegurar()` sigue este orden:
    1. Crea el token si no existe (32 bytes `SecureRandom` en hexadecimal).
    2. Intenta conectar. Si conecta y `puente.info.version` es la empaquetada, termina en **Listo**.
    3. Si conecta con otra versión, o no conecta: instala el puente (`instalarPuente`, espera 60 s) y luego lo detiene (`detenerPuente`, espera 15 s).
    4. Lo arranca (`arrancarPuente`, en segundo plano, espera 3 s). Un `Terminado(3)` significa que ya estaba en marcha y está bien. Otro `Terminado(c)` es **Fallo** con el final de `stderr`. `TiempoAgotado` significa que sigue en marcha, que es lo esperado.
    5. Intenta conectar hasta 10 veces, con 700 ms entre intentos. Termina en **Listo** o en **Fallo** con su pista.
  - Cada paso escribe una línea en `registro`.

- [ ] **Step 1: Pruebas que fallan**

```kotlin
@Test fun test_ya_conectado_con_misma_version_no_toca_termux()  // ningún ejecutar(); estado Listo("0.1.0")
@Test fun test_sin_conexion_instala_arranca_y_conecta()         // orden de llamadas: instalar, detener, arrancar; la conexión falla la primera vez y luego funciona → Listo
@Test fun test_version_distinta_reinstala_y_reinicia()          // info devuelve "0.0.9" → instala y reinicia; luego "0.1.0" → Listo
@Test fun test_puerto_ocupado_cuenta_como_en_marcha()           // arrancar → Terminado(3) → sigue conectando y queda Listo
@Test fun test_fallo_al_arrancar_muestra_stderr()               // arrancar → Terminado(4, stderr="token…") → Fallo y su mensaje contiene "token"
@Test fun test_termux_no_responde_da_fallo_con_pista()          // instalar → TiempoAgotado → Fallo y su pista menciona "allow-external-apps"
@Test fun test_token_se_genera_una_vez_y_se_reutiliza()         // dos asegurar() → el mismo token, de 64 caracteres hexadecimales
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*GestorPuenteTest*'`
Expected: FAIL

- [ ] **Step 3: Implementar `GestorPuente` y `Preferencias`**

Las esperas usan el reloj de corrutinas (`delay`), para que las pruebas corran con `runTest` sin esperas reales.

- [ ] **Step 4: Ejecutar y ver que pasan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): gestor que instala, arranca, actualiza y conecta el puente"
```

---

### Task 6: Configuración guiada

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/configuracion/PasosConfiguracion.kt` (modelo puro)
- Create: `app/src/main/java/dev/colmenide/app/configuracion/PantallaConfiguracion.kt` (Compose)
- Create: `app/src/main/java/dev/colmenide/app/configuracion/ConfiguracionViewModel.kt`
- Modify: `MainActivity.kt` (configuración si no está completa; si no, pantalla Puente)
- Test: `app/src/test/java/dev/colmenide/app/configuracion/PasosConfiguracionTest.kt`

**Interfaces:**
- Consumes: `Termux.instalado()`, `Termux.tienePermiso()`, `Termux.ejecutar` (Tarea 4); `GestorPuente.asegurar()` (Tarea 5); `Preferencias`.
- Produces:
  - `enum class Paso { INSTALAR_TERMUX, ABRIR_TERMUX, PERMITIR_APPS_EXTERNAS, PERMISO_COMANDOS, PROCESOS_SECUNDARIOS, BATERIA, PAQUETES_BASE, PUENTE, LISTO }`
  - `data class EstadoPasos(val hechos: Set<Paso>)`, `fun siguiente(estado: EstadoPasos, termuxInstalado: Boolean, tienePermiso: Boolean): Paso`. Devuelve el primer paso pendiente en el orden del enum. `INSTALAR_TERMUX` y `PERMISO_COMANDOS` se comprueban siempre de nuevo, aunque estén marcados como hechos (el usuario puede desinstalar Termux o retirar el permiso). Los demás quedan hechos cuando el usuario pulsa "Hecho" o cuando la app lo comprueba.
  - Contenido de cada paso, en español y sin jerga. Cada uno tiene un botón de acción y otro de "Hecho" o "Comprobar":
    - `INSTALAR_TERMUX`: enlace a F-Droid (`https://f-droid.org/packages/com.termux/`) y aviso de que la versión de Play Store no sirve.
    - `ABRIR_TERMUX`: botón "Abrir Termux" (launch intent de `com.termux`). Pide esperar a que termine de prepararse la primera vez.
    - `PERMITIR_APPS_EXTERNAS`: comando para copiar (`mkdir -p ~/.termux && echo "allow-external-apps = true" >> ~/.termux/termux.properties && termux-reload-settings`), con botones "Copiar" y "Abrir Termux".
    - `PERMISO_COMANDOS`: pide `com.termux.permission.RUN_COMMAND` con `rememberLauncherForActivityResult(RequestPermission)`.
    - `PROCESOS_SECUNDARIOS`: explica el interruptor "Desactivar restricciones de procesos secundarios" de Opciones de desarrollador en Android 14, cómo activar las Opciones de desarrollador (tocar 7 veces "Número de compilación"), y abre `Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS`.
    - `BATERIA`: botón para pedir que Android no restrinja ColmenIDE (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) y guía para poner Termux como "Sin restricciones" y en "Aplicaciones que nunca se suspenden".
    - `PAQUETES_BASE`: ejecuta `instalarPaquetesBase()` en segundo plano con un límite de 20 minutos y aviso de "esto puede tardar varios minutos y necesita internet". Si sale bien, queda hecho; si no, muestra la pista y las últimas líneas de stderr.
    - `PUENTE`: llama a `GestorPuente.asegurar()` y muestra sus pasos. Si termina en Listo, queda hecho.
  - La configuración guarda `hechos` en `Preferencias` y se retoma en el paso correcto.

- [ ] **Step 1: Pruebas que fallan**

```kotlin
@Test fun test_empieza_por_instalar_termux_si_no_esta()
@Test fun test_retoma_en_el_primer_paso_pendiente()            // hechos {INSTALAR..BATERIA} → PAQUETES_BASE
@Test fun test_termux_desinstalado_vuelve_al_primer_paso()     // aunque INSTALAR_TERMUX esté hecho, termuxInstalado=false → INSTALAR_TERMUX
@Test fun test_permiso_retirado_vuelve_a_pedirlo()
@Test fun test_todo_hecho_es_listo()
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*PasosConfiguracionTest*'`
Expected: FAIL

- [ ] **Step 3: Implementar el modelo, el ViewModel y las pantallas**

Una pantalla por paso, con número de paso ("Paso 3 de 8"), título, explicación corta, botón principal grande y botón secundario. El paso ABRIR_TERMUX se comprueba al volver a la app (`onResume`).

- [ ] **Step 4: Ejecutar pruebas y compilar**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest :app:assembleRelease`
Expected: PASS y `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): configuración guiada de Termux paso a paso"
```

---

### Task 7: Pantalla Puente con "Probar" y registro

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/puente/PruebaPuente.kt` (lógica pura)
- Create: `app/src/main/java/dev/colmenide/app/puente/PantallaPuente.kt`, `PuenteViewModel.kt`
- Create: `app/src/main/java/dev/colmenide/app/Registro.kt` (últimas 300 líneas, con hora)
- Test: `app/src/test/java/dev/colmenide/app/puente/PruebaPuenteTest.kt` (con cliente falso) y `PruebaPuenteRealTest.kt` (contra el puente real, reutilizando la fixture de la Tarea 3)

**Interfaces:**
- Consumes: `ClientePuente` (Tarea 3), `GestorPuente` (Tarea 5).
- Produces:
  - `data class PasoPrueba(val nombre: String, val ok: Boolean, val detalle: String)`
  - `class PruebaPuente(cliente: ClientePuente)` con `suspend fun ejecutar(alPaso: (PasoPrueba) -> Unit): List<PasoPrueba>`. Pasos en orden, y si uno falla los demás se marcan como no ejecutados:
    1. "Conexión y versión": `puente.info`.
    2. "Crear proyecto de prueba": `archivos.crear {ruta:"prueba-colmenide", tipo:"carpeta"}`; `YA_EXISTE` también vale.
    3. "Guardar y leer un archivo": `archivos.escribir` de `prueba-colmenide/hola.py` con `print('¡Hola desde ColmenIDE! ñ 😀')`, seguido de `archivos.leer`, que debe devolver el mismo texto.
    4. "Ejecutar Python": `sesiones.abrir {tipo:"proceso", comando:"python3 hola.py", cwd:"prueba-colmenide"}`. Junta `sesion.salida` hasta `sesion.terminada`; el código debe ser 0 y la salida debe contener `¡Hola desde ColmenIDE!`.
    5. "Git": `sesiones.abrir proceso "git --version"` debe terminar con 0.
    6. "Lenguajes": `paquetes.catalogo`; muestra cuáles de los cinco están instalados. Sirve de información y no falla.
  - Pantalla Puente: estado (`EstadoPuente`) con color; versión; botones **Probar**, **Reconectar** (`asegurar()`), **Reinstalar el puente** y **Copiar registro**. Copiar registro junta el registro de la app con las últimas 200 líneas de `~/.puente/puente.log`, que trae con `leerRegistroPuente()` en segundo plano con un límite de 10 s, y lo copia al portapapeles para enviárselo al desarrollador. También muestra la lista de pasos de la prueba con ✅/❌ y su detalle, y el registro desplegable.

- [ ] **Step 1: Pruebas que fallan**

```kotlin
@Test fun test_todo_bien_da_seis_pasos_ok()                       // cliente falso que responde bien
@Test fun test_fallo_en_un_paso_marca_los_siguientes_no_ejecutados()
@Test fun test_salida_de_python_se_decodifica_base64_utf8()        // datos_b64 con ñ y emoji partidos en dos eventos
@Test fun test_prueba_completa_contra_el_puente_real()             // PruebaPuenteRealTest: pasos 1–5 ok (el 6 es informativo; fuera de Termux no hay dpkg-query y debe quedar en "no disponible", no en ❌)
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest --tests '*PruebaPuente*'`
Expected: FAIL

- [ ] **Step 3: Implementar**

- [ ] **Step 4: Ejecutar pruebas y compilar**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest :app:assembleRelease`
Expected: PASS y `BUILD SUCCESSFUL`

- [ ] **Step 5: Commit**

```bash
git add app
git commit -m "feat(app): pantalla Puente con prueba paso a paso y registro"
```

---

### Task 8: Lista de comprobación y entrega

**Files:**
- Create: `docs/pruebas/2026-11-24-prueba-del-puente.md`

**Interfaces:**
- Consumes: APK de las Tareas 1–7.

- [ ] **Step 1: Escribir la lista de comprobación** (español sencillo)

Cómo instalar el APK (mismas notas que la prueba de editores; es otra app y convive con "Prueba de editores"). Seguir la configuración guiada. En la pantalla Puente, pulsar **Probar** y anotar ✅/❌ de los seis pasos. Pruebas de resistencia:
- Cerrar ColmenIDE y volver a abrirla: debe reconectar sola.
- Bloquear el teléfono 5 minutos y desbloquearlo: pulsar Reconectar si hace falta y volver a pulsar Probar.
- Cerrar Termux desde la lista de apps recientes: Reconectar debe volver a arrancar el puente.

Si algo falla, pulsar **Copiar registro** y enviar el texto.

- [ ] **Step 2: Construir el APK final y entregarlo**

Run: `./gradlew --max-workers=1 :app:testReleaseUnitTest :app:assembleRelease`
Expected: PASS y `BUILD SUCCESSFUL`. Enviar `app-release.apk` (renombrado `ColmenIDE-0.1.apk`) y la lista al dueño. El APK no va a Git.

- [ ] **Step 3: Commit**

```bash
git add docs/pruebas/2026-11-24-prueba-del-puente.md
git commit -m "docs: lista de comprobación de la prueba del puente"
```
