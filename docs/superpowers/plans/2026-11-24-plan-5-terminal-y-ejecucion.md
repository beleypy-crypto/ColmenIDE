# Plan 5: terminal, ejecución y vista previa

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dentro del proyecto, el dueño tiene terminales reales e interactivas
que siguen vivas aunque salga de la app, un botón **▶ Ejecutar** que sabe
compilar y ejecutar según el lenguaje y el tipo de proyecto, y una **vista
previa** de las webs que sirve el proyecto.

**Architecture:** Las sesiones (PTY) viven en el puente (`sesiones.*`); la app
solo las muestra. El emulador es el de Termux como biblioteca
(`terminal-emulator` y `terminal-view` v0.118.3, Apache 2.0, de JitPack): se usa
su `TerminalEmulator` (alimentado con los bytes de `sesion.salida`) y su
`TerminalRenderer` dentro de una vista propia, `VistaTerminal`, que manda el
teclado al puente. La detección de ▶ Ejecutar es una función pura y probada.
La vista previa es un `WebView` limitado a `127.0.0.1`/`localhost`.

**Tech Stack:** el del plan 4 más `com.github.termux.termux-app:terminal-view:v0.118.3`
(trae `terminal-emulator`), repositorio `https://jitpack.io` solo para ese grupo.

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`
(§2 objetivos y anti-objetivos, §6.1 espacio de trabajo y barra de teclas,
§6.3 terminales y procesos, §6.4 ejecución por lenguaje, §7 seguridad).
Protocolo: `puente/README.md` (sesiones y eventos `sesion.*`).

## Global Constraints

- Todo lo de los planes 3 y 4 sigue vigente.
- Terminal: `TERM=xterm-256color` (lo pone el puente). Interactiva: programas que piden datos, servidores con salida en vivo, `Ctrl+C`. No se pierde salida: al volver a la app o tras reconectar, la terminal se rehace con `sesiones.adjuntar` (historial del puente) y luego sigue con los eventos.
- Las sesiones siguen vivas aunque se cierre o se salga de la app (son del puente). Cerrar una pestaña de terminal la termina (`sesiones.cerrar`).
- Teclado de la terminal sin sugerencias ni autocorrección (`TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | TYPE_TEXT_FLAG_NO_SUGGESTIONS`, como Termux). La barra de teclas (Tab, Esc, Ctrl, Alt, flechas, Inicio, Fin, símbolos) funciona en la terminal: Ctrl + letra manda el carácter de control; Alt antepone `ESC`.
- ▶ Ejecutar (§6.4), con `colmenide.json` (`{"ejecutar": "<comando>"}`) en la raíz del proyecto para cambiarlo:

| Si el proyecto tiene… | Comando |
|---|---|
| `colmenide.json` con `ejecutar` | ese comando |
| `package.json` | `npm install && ` si falta `node_modules`; luego `npm run dev` si hay script `dev`, si no `npm start` si hay `start`, si no `node <main o index.js>` |
| `Cargo.toml` | `cargo run` |
| `pom.xml` | `mvn -q compile exec:java` |
| `build.gradle` o `build.gradle.kts` | `gradle run` |
| `CMakeLists.txt` | `cmake -S . -B build && cmake --build build && ./build/<primer add_executable>` |
| `Makefile` | `make run` si tiene la regla `run:`; si no `make` |
| `requirements.txt` o `pyproject.toml` | se ofrece antes `pip install -r requirements.txt` (o `pip install .`); luego `python <archivo .py activo, o main.py, o app.py>` |
| `index.html` (sin `package.json`) | `python -m http.server 8000 --bind 127.0.0.1` |
| Archivo activo suelto | `.py` → `python`; `.js`/`.mjs` → `node`; `.java` → `java Archivo.java`; `.cpp`/`.cc` → `clang++ -std=c++20 … -o .colmenide/<nombre> && ./.colmenide/<nombre>`; `.c` → `clang -std=c17 …`; `.rs` → `rustc … -o .colmenide/<nombre> && ./.colmenide/<nombre>`; `.sh` → `bash` |

  Las rutas de archivo van entre comillas simples de shell. Antes de ejecutar se guarda todo. La salida va a una pestaña «▶ …» del panel de terminales, con botón **Detener** (`INT`, y `KILL` si a los 3 s sigue vivo) y el código de salida al terminar.
- Vista previa: cuando una sesión del proyecto publica una URL local (`sesion.url`), se ofrece abrirla. Solo `http://127.0.0.1`, `localhost`, `[::1]` y `0.0.0.0` (→ `127.0.0.1`); cualquier otro enlace se abre en el navegador del teléfono.
- Sin dependencias GPL: la app de Termux es GPLv3, pero `terminal-emulator` y `terminal-view` son Apache 2.0. No se usa su JNI (`libtermux.so` se excluye del APK).

## Review Focus

1. **Ráfagas de salida** (`npm install`, compilar Rust, `yes`): no se pierde ni se desordena salida, y la app no se congela. Prueba `test_rafaga_de_salida_llega_entera_y_en_orden` (Tarea 1).
2. **Reconexión con sesiones vivas** (Android mata la conexión, el teléfono se bloquea): la terminal se rehace con el historial y sigue recibiendo. Prueba `test_reconectar_rehace_la_terminal_con_el_historial` (Tarea 3).
3. **Nombres de archivo con espacios, comillas o `$`** al construir el comando de ▶ Ejecutar: nunca se interpretan como shell. Prueba `test_rutas_con_espacios_y_comillas` (Tarea 4).
4. **Texto con acentos, emoji y caracteres partidos entre dos eventos** (UTF-8 de varios bytes): se ven bien en la terminal. Prueba `test_utf8_partido_entre_eventos` (Tarea 2).
5. **URL de la vista previa que no es local** o con `0.0.0.0`: no se carga dentro de la app / se corrige a `127.0.0.1`. Prueba `test_solo_urls_locales` (Tarea 5).

---

### Task 1: Eventos sin pérdidas y sesiones remotas

**Files:**
- Modify: `app/src/main/java/dev/colmenide/app/puente/ClientePuente.kt` (entrega de eventos con espera en lugar de `tryEmit`)
- Create: `app/src/main/java/dev/colmenide/app/terminal/SesionesRemotas.kt`
- Test: `app/src/test/java/dev/colmenide/app/terminal/SesionesRemotasTest.kt`

**Interfaces:**
- Produces:
  - `enum class TipoSesion { TERMINAL, PROCESO }`; `data class InfoSesion(val id: String, val tipo: TipoSesion, val comando: String?, val cwd: String, val viva: Boolean, val codigoSalida: Int?, val urls: List<String>)`; `data class Adjunto(val historial: ByteArray, val viva: Boolean, val codigoSalida: Int?, val urls: List<String>)`.
  - `sealed interface EventoSesion { val id: String; data class Salida(id, datos: ByteArray); data class Terminada(id, codigo: Int); data class Url(id, url: String); data class Desincronizada(id) }`.
  - `class SesionesRemotas(canal: CanalPuente)` con `abrir(tipo, cwd: String, comando: String? = null, columnas: Int = 80, filas: Int = 24): String`, `adjuntar(id): Adjunto`, `escribir(id, datos: ByteArray)`, `redimensionar(id, columnas, filas)`, `senal(id, senal: String)`, `cerrar(id)`, `listar(): List<InfoSesion>`, `val eventos: Flow<EventoSesion>`.

- [ ] **Step 1: Pruebas que fallan** (contra el puente real)

`test_abrir_proceso_y_recibir_salida_y_fin` (`printf 'hola ñ\n'` → la salida decodificada contiene `hola ñ` y llega `Terminada(codigo = 0)`), `test_terminal_interactiva` (abre `TERMINAL`, escribe `echo $((6*7))\r`, la salida contiene `42`; `senal("INT")` no falla), `test_adjuntar_devuelve_el_historial`, `test_listar_y_cerrar`, `test_url_local_se_publica` (proceso `echo http://127.0.0.1:5173/` → `Url("http://127.0.0.1:5173")`), `test_rafaga_de_salida_llega_entera_y_en_orden` (proceso `seq 1 20000` con un recolector lento — `delay(1)` cada 50 eventos — recibe exactamente las líneas `1..20000` en orden).

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.terminal.SesionesRemotasTest'`

- [ ] **Step 3: Implementar**

`ClientePuenteOkHttp`: los avisos se entregan con `emit` (esperando) desde el hilo de lectura de OkHttp (`runBlocking`), con `extraBufferCapacity = 1024`; así un recolector lento frena la lectura (el puente ya maneja esa presión con `sesion.desincronizada`) en vez de perder eventos. `SesionesRemotas.eventos` traduce `sesion.salida|terminada|url|desincronizada`.

- [ ] **Step 4: Ejecutar y ver que pasan** (y toda la suite)
- [ ] **Step 5: Commit** — `feat(app): sesiones del puente sin pérdida de salida`

---

### Task 2: Motor y vista de terminal

**Files:**
- Modify: `settings.gradle.kts` (repositorio JitPack limitado a `com.github.termux.termux-app`), `gradle/libs.versions.toml`, `app/build.gradle.kts` (dependencia; `packaging { jniLibs { excludes += "**/libtermux.so" } }`)
- Create: `app/src/main/java/dev/colmenide/app/terminal/MotorTerminal.kt`, `TeclasTerminal.kt`, `VistaTerminal.kt`
- Test: `app/src/test/java/dev/colmenide/app/terminal/MotorTerminalTest.kt`, `TeclasTerminalTest.kt`

**Interfaces:**
- Consumes: `Tecla`, `Modificadores` (plan 4, Tarea 6).
- Produces:
  - `class MotorTerminal(columnas: Int, filas: Int, alEnviar: (ByteArray) -> Unit)` con `val emulador: TerminalEmulator`, `fun recibir(datos: ByteArray)`, `fun reiniciar(historial: ByteArray)` (emulador nuevo con el historial), `fun redimensionar(columnas, filas): Boolean` (true si cambió), `fun texto(): String` (pantalla + historial, para copiar), `var alCambiar: () -> Unit`.
  - `object TeclasTerminal { fun texto(texto: String, m: Modificadores): ByteArray; fun tecla(t: Tecla, m: Modificadores, cursorAplicacion: Boolean): ByteArray? }` — Ctrl + `a..z`/`@[\]^_`/espacio → byte de control; Alt → `ESC` delante; flechas/Inicio/Fin/Tab/Esc → secuencias de `KeyHandler.getCode` (con modo cursor de aplicación).
  - `class VistaTerminal(context) : View` con `var motor: MotorTerminal?`, `var alEscribir: (ByteArray) -> Unit`, `var alRedimensionar: (columnas: Int, filas: Int) -> Unit`, `var modificadores: () -> Modificadores` y `var alConsumirModificadores: () -> Unit`, `fun tamanoLetra(sp: Float)`. Dibuja con `TerminalRenderer`; tocar pide el foco y abre el teclado; arrastrar en vertical recorre el historial; `onCreateInputConnection` con el tipo de entrada de Termux (texto → bytes UTF-8 aplicando Ctrl/Alt; borrar → `0x7F`; Enter → `\r`); teclas físicas con `KeyHandler`.
  - Colores de la terminal con la marca: fondo `#1A1209`, texto `#FFF3D1`, cursor `#F5A800`.

- [ ] **Step 1: Pruebas que fallan**

`MotorTerminalTest`: `test_texto_y_saltos_de_linea` (`"hola\r\nmundo"` → `texto()` contiene las dos líneas), `test_colores_ansi_no_ensucian_el_texto` (`"\u001b[31mrojo\u001b[0m"` → `rojo` sin `[31m`), `test_utf8_partido_entre_eventos` (los bytes de `"ñ😀"` llegan en dos `recibir` partidos a mitad de carácter → `texto()` contiene `ñ😀`), `test_redimensionar` (true al cambiar, false si es igual), `test_reiniciar_con_historial`, `test_respuestas_del_emulador_van_al_puente` (`"\u001b[6n"` — pregunta por el cursor — hace que `alEnviar` reciba `ESC[1;1R`).
`TeclasTerminalTest`: Ctrl+`c` → `0x03`, Ctrl+`C` → `0x03`, Ctrl+`[` → `0x1B`, Alt+`x` → `ESC x`, Ctrl+Alt+`c` → `ESC 0x03`, `"é"` sin modificadores → bytes UTF-8, flecha arriba → `ESC[A` (normal) y `ESC OA` (cursor de aplicación), Tab → `\t`, Esc → `0x1B`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.terminal.*Terminal*'`

- [ ] **Step 3: Implementar dependencias, motor, teclas y vista**
- [ ] **Step 4: Ejecutar y ver que pasan; compilar el APK** (`:app:assembleRelease`) y comprobar que no lleva `libtermux.so` (`unzip -l … | grep -c libtermux` → 0)
- [ ] **Step 5: Commit** — `feat(app): emulador de terminal de Termux sobre el puente`

---

### Task 3: Panel de terminales

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/terminal/TerminalesViewModel.kt`, `PanelTerminales.kt`
- Modify: `app/src/main/java/dev/colmenide/app/espacio/PantallaEspacio.kt` (panel inferior: oculto / mitad / completo), `MainActivity.kt`
- Test: `app/src/test/java/dev/colmenide/app/terminal/TerminalesViewModelTest.kt`

**Interfaces:**
- Consumes: `SesionesRemotas`, `MotorTerminal` (Tareas 1–2), `CanalPuente.clientes`.
- Produces:
  - `data class PestanaTerminal(val id: String, val tipo: TipoSesion, val titulo: String, val viva: Boolean, val codigoSalida: Int?)`.
  - `class TerminalesViewModel(canal: CanalPuente)` (uno por Activity) con `fun usarProyecto(nombre: String)` (recupera las sesiones vivas del proyecto con `listar`, filtrando por `cwd`), `val pestanas: StateFlow<List<PestanaTerminal>>`, `val activa: StateFlow<String?>`, `fun motor(id): MotorTerminal?`, `fun nuevaTerminal()`, `fun ejecutar(titulo: String, comando: String): String`, `fun activar(id)`, `fun cerrar(id)`, `fun detener(id)`, `fun escribir(id, datos)`, `fun redimensionar(id, columnas, filas)`, `val urls: SharedFlow<String>` (URLs locales nuevas de sesiones del proyecto).
  - Con cada cliente nuevo de `canal.clientes`: `adjuntar` cada sesión conocida y `MotorTerminal.reiniciar(historial)`; con `Desincronizada` lo mismo para esa sesión.

- [ ] **Step 1: Pruebas que fallan** (puente real, `Dispatchers.setMain` como en el plan 4)

`test_nueva_terminal_recibe_salida` (escribir `echo hola\r` → el motor muestra `hola`), `test_ejecutar_muestra_el_codigo_de_salida` (`ejecutar("prueba", "exit 3")` → la pestaña queda `viva = false`, `codigoSalida = 3`), `test_reconectar_rehace_la_terminal_con_el_historial` (salida antes de cortar; cliente nuevo → el motor nuevo contiene esa salida y la salida posterior también llega), `test_usar_proyecto_recupera_sesiones_vivas` (otra instancia del ViewModel encuentra la terminal abierta antes en ese proyecto y no las de otro), `test_detener_manda_int_y_luego_kill` (proceso `trap '' INT; sleep 60` termina igualmente).

- [ ] **Step 2: Ejecutarlas y ver que fallan**
- [ ] **Step 3: Implementar el ViewModel y el panel**

Panel: fila de pestañas (`Terminal 1`, `▶ main.py`, con «×»), botón «+» (nueva terminal), Copiar (todo el texto) y Pegar, Detener en procesos vivos, «Terminó con el código N» al acabar, `VistaTerminal` de la sesión activa, barra de teclas (sin Deshacer/Rehacer) con el teclado abierto. En el espacio de trabajo, un botón Terminal en la barra superior alterna el panel: oculto → mitad de la pantalla → pantalla completa.

- [ ] **Step 4: Ejecutar y ver que pasan**
- [ ] **Step 5: Commit** — `feat(app): terminales del proyecto en un panel`

---

### Task 4: ▶ Ejecutar

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/ejecucion/DeteccionEjecucion.kt`
- Modify: `app/src/main/java/dev/colmenide/app/espacio/EspacioViewModel.kt`, `PantallaEspacio.kt` (botón ▶ y diálogo de dependencias)
- Test: `app/src/test/java/dev/colmenide/app/ejecucion/DeteccionEjecucionTest.kt`

**Interfaces:**
- Produces:
  - `data class PlanEjecucion(val titulo: String, val comando: String, val preparacion: String? = null)` (`preparacion` = instalar dependencias, se ofrece antes).
  - `fun comillas(texto: String): String` (comillas simples de shell).
  - `fun detectarEjecucion(archivos: Set<String>, activo: String?, leer: (String) -> String?): PlanEjecucion?` — `archivos` y `activo` relativos al proyecto (incluye carpetas como `node_modules`); `leer` da el contenido de `colmenide.json`, `package.json`, `CMakeLists.txt` o `Makefile`. `null` si no hay nada que ejecutar.
  - `EspacioViewModel.prepararEjecucion(): PlanEjecucion?` (lista la raíz del proyecto, lee los archivos necesarios y guarda todo antes).

- [ ] **Step 1: Pruebas que fallan** (tabla de Global Constraints)

`test_configuracion_propia_manda`, `test_node_con_y_sin_node_modules`, `test_node_prefiere_dev_luego_start_luego_main`, `test_cargo`, `test_maven_y_gradle`, `test_cmake_usa_el_primer_ejecutable`, `test_make_con_y_sin_run`, `test_python_con_requirements_ofrece_instalar`, `test_python_usa_el_activo_o_main`, `test_web_estatica_sirve_con_python`, `test_archivos_sueltos_por_extension` (py, js, java, cpp, c, rs, sh), `test_rutas_con_espacios_y_comillas` (`mi programa.py` → `python 'mi programa.py'`; `l'apóstrofo.py` → `python 'l'\''apóstrofo.py'`; `$HOME.py` sin expandir), `test_nada_que_ejecutar` (`README.md` activo y sin marcadores → `null`), `test_json_mal_formado_no_rompe` (`package.json` roto → `npm start`).

- [ ] **Step 2: Ejecutarlas y ver que fallan**
- [ ] **Step 3: Implementar la detección y el botón**

▶ en la barra superior: guarda todo, detecta y llama a `TerminalesViewModel.ejecutar(titulo, comando)`, abre el panel en la pestaña nueva. Con `preparacion`, diálogo «Este proyecto tiene dependencias (requirements.txt). ¿Instalarlas antes de ejecutar?» → «Instalar y ejecutar» / «Solo ejecutar». Sin plan: aviso «No sé cómo ejecutar este proyecto. Abre el archivo que quieres ejecutar o crea colmenide.json con {"ejecutar": "tu comando"}.».

- [ ] **Step 4: Ejecutar y ver que pasan**
- [ ] **Step 5: Commit** — `feat(app): botón Ejecutar según el lenguaje y el proyecto`

---

### Task 5: Vista previa web y APK 0.3.0

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/vista/VistaPrevia.kt` (`urlVistaPrevia`), `PantallaVistaPrevia.kt`
- Modify: `app/src/main/java/dev/colmenide/app/Navegacion.kt` (`Pantalla.VistaPrevia(url)`), `MainActivity.kt`, `espacio/PantallaEspacio.kt` (aviso «Hay una web en marcha en …» con «Ver»), `app/build.gradle.kts` (`versionCode = 4`, `versionName = "0.3.0"`)
- Test: `app/src/test/java/dev/colmenide/app/vista/VistaPreviaTest.kt`

**Interfaces:**
- Produces: `fun urlVistaPrevia(url: String): String?` — devuelve la URL a cargar (con `0.0.0.0` cambiado a `127.0.0.1` y `/` final si no tiene ruta) o `null` si no es local; `fun esLocal(url: String): Boolean`.

- [ ] **Step 1: Prueba que falla**

`test_solo_urls_locales`: `http://localhost:5173` → `http://localhost:5173/`; `http://0.0.0.0:8000/` → `http://127.0.0.1:8000/`; `http://[::1]:3000/x` igual; `https://example.com` → `null`; `http://127.0.0.1.example.com:80` → `null`; `javascript:alert(1)` → `null`.

- [ ] **Step 2: Ejecutarla y ver que falla**
- [ ] **Step 3: Implementar**

`PantallaVistaPrevia`: barra con Volver, la URL, Recargar y «Abrir en el navegador»; `WebView` con JavaScript y `domStorage`; `shouldOverrideUrlLoading` deja dentro solo lo local y manda el resto al navegador (`Intent.ACTION_VIEW`); error de carga → «No se pudo abrir la página. ¿Sigue en marcha el servidor?» con Reintentar.

- [ ] **Step 4: Ejecutar todas las pruebas, compilar el APK y comprobar la versión**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest :app:assembleRelease` y `aapt2 dump badging … | head -1`
Expected: BUILD SUCCESSFUL; `versionCode='4' versionName='0.3.0'`

- [ ] **Step 5: Commit** — `feat(app): vista previa web (0.3.0)`
