# Plan 4: proyectos y editor

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Con la app ya conectada al puente, el dueño puede crear proyectos
desde plantillas, abrirlos, recorrer y gestionar sus archivos, y editarlos con
Sora en pestañas, con barra de teclas, buscar/reemplazar y guardado automático
que no pierde trabajo.

**Architecture:** Todo acceso a archivos pasa por el puente (`archivos.*`). Una
capa `CanalPuente` da a toda la app el cliente conectado en cada momento
(reconecta sola) y sus eventos. Encima, clases Kotlin puras y probadas en la
JVM: `ArchivosRemotos`, `Proyectos` + `Plantillas`, `ArbolArchivos`,
`Pestanas`, `GuardadoDocumentos` (autoguardado, borradores locales y
conflictos). La interfaz es Compose con una navegación propia muy simple
(Inicio → Espacio de trabajo, y Puente). El editor es Sora (`CodeEditor`) con
gramáticas TextMate empaquetadas en el APK.

**Tech Stack:** el del plan 3 más Sora 0.24.7 (`editor`, `language-textmate`)
y las gramáticas/temas de npm `tm-grammars@1.32.22` y `tm-themes@1.12.12`
(copiados a assets al compilar).

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`
(§2 objetivos y anti-objetivos, §3 restricciones, §6.1 pantallas, §6.2 editor).
Protocolo: `puente/README.md`.

## Global Constraints

- Todo lo del plan 3 sigue vigente (paquete `dev.colmenide.app`, minSdk 26, compileSdk 37.2, targetSdk 36, paleta de `marca/`, español claro, sin dependencias GPL, sin almacenamiento compartido).
- Los proyectos son las carpetas de primer nivel de la raíz del puente (`~/proyectos`). Las rutas del protocolo son relativas a esa raíz: el archivo `main.py` del proyecto `hola` es `hola/main.py`.
- Anti-objetivo: **no perder trabajo**. Cada cambio queda en un borrador local (memoria privada de la app) en menos de 0,5 s y se guarda en Termux en menos de 2 s, al cambiar de pestaña y al salir a segundo plano. Nunca se sobrescribe sin preguntar un archivo que cambió en el disco.
- Editor: Sora con `inputType` `TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_WEB_EDIT_TEXT | TYPE_TEXT_FLAG_MULTI_LINE` (sin autocorrección) y salto de cierres `)]}"'` (lo que eligió el dueño en el plan 1).
- Barra de teclas: Tab, Esc, Ctrl, Alt, ← → ↑ ↓, Inicio, Fin, `{ } [ ] ( ) < > ; : " ' = / \ | _ -`, Deshacer y Rehacer; desplazable; botones de al menos 48 dp.
- Archivos que no son texto UTF-8 o de más de 8 MiB no se abren en el editor: se explica por qué.
- Interfaz pensada para el dedo: objetivos táctiles ≥ 48 dp. En pantallas de 700 dp o más de ancho (la tablet del dueño) el explorador puede quedar fijo a la izquierda.

## Review Focus

1. **Android mata la app con cambios sin guardar, o el puente no responde al guardar**: al reabrir el archivo se recupera el borrador y se avisa. Pruebas `test_borrador_se_recupera_al_reabrir` y `test_sin_conexion_conserva_borrador_y_reintenta` (Tarea 5).
2. **El archivo cambia fuera del editor** (`git pull`, `npm install`, otra pestaña de terminal): si no hay cambios propios se recarga solo; si los hay, no se sobrescribe sin preguntar. Pruebas `test_cambio_externo_sin_cambios_propios_recarga` y `test_conflicto_no_sobrescribe_sin_preguntar` (Tarea 5).
3. **Nombres de proyecto y de archivo raros**: espacios, tildes, emoji se aceptan; vacío, `.`, `..`, con `/` o que empiezan por `.` se rechazan con un mensaje. Prueba `test_validar_nombres` (Tarea 2).
4. **Archivos binarios o enormes**: no se abren en el editor, sin colgar la app. Prueba `test_binario_no_se_abre_en_el_editor` (Tarea 5).
5. **Renombrar o borrar un archivo o carpeta con pestañas abiertas**: las pestañas siguen al archivo o se cierran, y su borrador no queda huérfano. Pruebas `test_renombrar_carpeta_mueve_pestanas` (Tarea 4) y `test_renombrado_mueve_documento_y_borrador` (Tarea 5).

---

### Task 1: Canal del puente y archivos remotos

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/puente/CanalPuente.kt`
- Modify: `app/src/main/java/dev/colmenide/app/puente/GestorPuente.kt` (exponer `clienteActual`)
- Modify: `app/src/main/java/dev/colmenide/app/Aplicacion.kt` (`val canal: CanalPuente`)
- Create: `app/src/main/java/dev/colmenide/app/archivos/ArchivosRemotos.kt`
- Test: `app/src/test/java/dev/colmenide/app/archivos/ArchivosRemotosTest.kt`, `app/src/test/java/dev/colmenide/app/puente/GestorPuenteTest.kt`

**Interfaces:**
- Produces:
  - `interface CanalPuente { suspend fun llamar(metodo: String, params: JsonObject = JsonObject(emptyMap())): JsonObject; val eventos: Flow<Evento>; val clientes: Flow<ClientePuente> }` — `clientes` emite cada cliente nuevo que queda conectado (para volver a vigilar carpetas o adjuntar sesiones tras reconectar).
  - `class PuenteCompartido(gestor: GestorPuente) : CanalPuente` — `llamar` usa el cliente conectado; si no hay, llama una vez a `gestor.asegurar()` y, si no queda listo, lanza `ErrorPuente("DESCONECTADO", <mensaje del fallo>)`.
  - `class CanalDeCliente(cliente: ClientePuente) : CanalPuente` (para pruebas y usos simples).
  - `GestorPuente.clienteActual: StateFlow<ClientePuente?>` (se actualiza en `listo`).
  - `enum class TipoEntrada { ARCHIVO, CARPETA, ENLACE }`, `data class Entrada(nombre: String, tipo: TipoEntrada, tamano: Long, modificado: Long)`, `data class ArchivoLeido(texto: String?, modificado: Long)` (`texto == null` si no es UTF-8).
  - `interface ArchivosDeTexto { suspend fun leer(ruta: String): ArchivoLeido; suspend fun escribir(ruta: String, texto: String, modificadoEsperado: Long? = null): Long }`
  - `class ArchivosRemotos(canal: CanalPuente) : ArchivosDeTexto` con además `listar(ruta): List<Entrada>`, `crear(ruta, carpeta: Boolean)`, `renombrar(desde, hasta)`, `borrar(ruta)`, `vigilar(ruta, intervaloSegundos: Double = 1.0): String`, `dejarDeVigilar(id: String)`, y `fun unir(vararg partes: String): String` (une con `/` ignorando vacíos).

- [ ] **Step 1: Pruebas que fallan**

`ArchivosRemotosTest` contra el puente real (`PuenteDePrueba.arrancar()` + `CanalDeCliente(ClientePuenteOkHttp(...))`):
`test_crear_escribir_leer_listar` (crea carpeta `p`, escribe `p/á.txt` con `"hola 😀\n"`, `leer` devuelve el mismo texto y un `modificado` igual al de `escribir`; `listar("p")` tiene una entrada `ARCHIVO` llamada `á.txt`), `test_escribir_con_esperado_distinto_da_conflicto` (`ErrorPuente.codigo == "CONFLICTO"`), `test_binario_se_lee_sin_texto` (escribe bytes `0xFF 0xFE` directamente en el disco del puente y `leer(...).texto == null`), `test_renombrar_y_borrar`, `test_vigilar_avisa_de_cambios` (tras `vigilar("p", 0.2)`, escribir `p/b.txt` en el disco produce un `Evento("archivos.cambio")` con `rutas` que contiene `"p/b.txt"`).
En `GestorPuenteTest`: `test_cliente_actual_se_publica_al_quedar_listo`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.archivos.*' --tests 'dev.colmenide.app.puente.GestorPuenteTest'`
Expected: FAIL (no compilan: faltan las clases)

- [ ] **Step 3: Implementar `CanalPuente`, `PuenteCompartido`, `CanalDeCliente`, `clienteActual` y `ArchivosRemotos`**

`PuenteCompartido.eventos` = `clienteActual.flatMapLatest { it?.eventos ?: emptyFlow() }`; `clientes` = `clienteActual.filterNotNull()`. `ArchivosRemotos` traduce los resultados JSON de `puente/README.md` (`tipo` `archivo|carpeta|enlace`; `codificacion` `base64` → `texto = null`). `Aplicacion.canal` = `PuenteCompartido(gestor)`.

- [ ] **Step 4: Ejecutar y ver que pasan**

Run: el mismo comando del Step 2. Expected: PASS

- [ ] **Step 5: Commit**

`git commit -m "feat(app): canal compartido del puente y archivos remotos"`

---

### Task 2: Proyectos, plantillas, Inicio y navegación

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/proyectos/Plantillas.kt`, `Proyectos.kt`, `InicioViewModel.kt`, `PantallaInicio.kt`
- Create: `app/src/main/java/dev/colmenide/app/Navegacion.kt`
- Modify: `app/src/main/java/dev/colmenide/app/MainActivity.kt`
- Test: `app/src/test/java/dev/colmenide/app/proyectos/PlantillasTest.kt`, `ProyectosTest.kt`

**Interfaces:**
- Consumes: `ArchivosRemotos` (Tarea 1).
- Produces:
  - `enum class Plantilla(val titulo: String, val descripcion: String) { VACIO, PYTHON, NODE, EXPRESS, WEB, REACT, JAVA, CPP, RUST }` y `fun Plantilla.archivos(proyecto: String): Map<String, String>` (rutas relativas al proyecto → contenido).
  - `fun validarNombre(nombre: String): String?` (mensaje de error o `null`).
  - `data class Proyecto(val nombre: String, val modificado: Long)`; `class Proyectos(archivos: ArchivosRemotos)` con `listar(): List<Proyecto>`, `crear(nombre: String, plantilla: Plantilla)`, `renombrar(viejo, nuevo)`, `borrar(nombre)`.
  - `sealed interface Pantalla { data object Inicio; data class Espacio(val proyecto: String); data object Puente }` y `class Navegacion { val pila: StateFlow<List<Pantalla>>; fun ir(p: Pantalla); fun atras(): Boolean }`.

Contenido de las plantillas (cada una con su `.gitignore`):
- `VACIO`: solo la carpeta.
- `PYTHON`: `main.py` que imprime `¡Hola desde ColmenIDE!`.
- `NODE`: `package.json` (`"scripts": {"start": "node index.js"}`) e `index.js`.
- `EXPRESS`: `package.json` (dependencia `express` `^5.1.0`, `start` = `node server.js`), `server.js` que escucha en `127.0.0.1:3000` e imprime `http://127.0.0.1:3000`, y `public/index.html`.
- `WEB`: `index.html`, `estilos.css`, `app.js`.
- `REACT`: `package.json` (`dev` = `vite --host 127.0.0.1`, `react`/`react-dom` `^19.0.0`, `vite` `^7.0.0`, `@vitejs/plugin-react` `^5.0.0`), `vite.config.js`, `index.html`, `src/main.jsx`, `src/App.jsx`.
- `JAVA`: `Main.java` (se ejecuta con `java Main.java`).
- `CPP`: `main.cpp` y `CMakeLists.txt` (C++20, `add_executable(main main.cpp)`).
- `RUST`: `Cargo.toml` (nombre del paquete derivado del proyecto: minúsculas, `[a-z0-9_]`, empieza por letra, `app` si queda vacío) y `src/main.rs`.

- [ ] **Step 1: Pruebas que fallan**

`PlantillasTest`: `test_cada_plantilla_tiene_su_archivo_principal` (PYTHON→`main.py`, NODE→`index.js`, EXPRESS→`server.js`, WEB→`index.html`, REACT→`src/App.jsx`, JAVA→`Main.java`, CPP→`main.cpp`, RUST→`src/main.rs`; VACIO → mapa vacío), `test_package_json_es_json_valido` (NODE, EXPRESS, REACT se analizan con `Json.parseToJsonElement`), `test_nombre_de_paquete_rust` (`"Mi App ñ"` → `name = "mi_app"`; `"123"` → `"app"`).
`ProyectosTest`: `test_validar_nombres` (acepta `"mi app"`, `"día 1"`, `"🐝"`; rechaza `""`, `"   "`, `"."`, `".."`, `"a/b"`, `".oculto"` y uno de 81 caracteres); contra el puente real: `test_crear_desde_plantilla_y_listar` (crear `"hola"` con `REACT` deja `hola/src/App.jsx` legible y `listar()` contiene `hola`), `test_crear_dos_veces_da_ya_existe`, `test_las_carpetas_ocultas_no_son_proyectos`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.proyectos.*'`
Expected: FAIL

- [ ] **Step 3: Implementar plantillas, validación y `Proyectos`**

`crear` comprueba el nombre, crea la carpeta del proyecto (si ya existe: `ErrorPuente("YA_EXISTE", "Ya hay un proyecto con ese nombre.")`), luego las subcarpetas necesarias y escribe cada archivo.

- [ ] **Step 4: Ejecutar y ver que pasan**

- [ ] **Step 5: Inicio y navegación**

`InicioViewModel(app)`: lista de proyectos (recarga al conectarse un cliente y tras cada cambio), `crear`, `renombrar`, `borrar`, mensajes de error en español. `PantallaInicio`: encabezado con el logotipo de texto "ColmenIDE", estado del puente (punto de color, toca → Puente), botón grande «Nuevo proyecto» (diálogo con nombre y la lista de plantillas con su descripción), lista de proyectos (tocar abre; menú con Renombrar y Borrar con confirmación que nombra el proyecto), estado vacío («Todavía no hay proyectos. Crea el primero.»). `MainActivity`: `PuenteViewModel` a nivel de la Activity (su reconexión automática vale para todas las pantallas) y `BackHandler` que llama a `Navegacion.atras()`.

- [ ] **Step 6: Compilar y ejecutar todas las pruebas**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest :app:assembleRelease`
Expected: BUILD SUCCESSFUL

- [ ] **Step 7: Commit**

`git commit -m "feat(app): proyectos con plantillas y pantalla de inicio"`

---

### Task 3: Explorador de archivos

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/espacio/ArbolArchivos.kt`, `PanelExplorador.kt`
- Test: `app/src/test/java/dev/colmenide/app/espacio/ArbolArchivosTest.kt`

**Interfaces:**
- Consumes: `Entrada`, `TipoEntrada` (Tarea 1).
- Produces:
  - `fun interface Listador { suspend fun listar(ruta: String): List<Entrada> }` (`ArchivosRemotos::listar`).
  - `data class Nodo(val ruta: String, val nombre: String, val tipo: TipoEntrada, val nivel: Int, val expandido: Boolean)`.
  - `class ArbolArchivos(raiz: String, listador: Listador)` con `val nodos: StateFlow<List<Nodo>>`, `suspend fun cargar()`, `suspend fun alternar(ruta: String)`, `suspend fun refrescar(rutas: Collection<String>, todo: Boolean = false)`, `suspend fun revelar(ruta: String)`.

- [ ] **Step 1: Pruebas que fallan** (con un `Listador` en memoria)

`test_carga_la_raiz_con_carpetas_primero`, `test_oculta_la_carpeta_git`, `test_alternar_expande_y_contrae`, `test_refrescar_vuelve_a_listar_solo_carpetas_cargadas` (un cambio en `p/src/a.py` vuelve a listar `p/src` si está expandida y no lista carpetas contraídas), `test_refrescar_todo_si_truncado`, `test_carpeta_borrada_deja_de_estar_expandida` (el listador lanza `ErrorPuente("NO_EXISTE", …)`), `test_revelar_expande_los_padres`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.espacio.ArbolArchivosTest'`

- [ ] **Step 3: Implementar `ArbolArchivos`**

- [ ] **Step 4: Ejecutar y ver que pasan**

- [ ] **Step 5: `PanelExplorador`**

`LazyColumn` con sangría por nivel, icono por tipo (carpeta abierta/cerrada, archivo), filas de 48 dp; tocar carpeta la alterna, tocar archivo llama a `alAbrir(ruta)`; pulsación larga → menú: Nuevo archivo, Nueva carpeta, Renombrar, Borrar (confirmación que nombra el elemento). Encabezado con el nombre del proyecto y botones Nuevo archivo / Nueva carpeta en la raíz. Los nombres se validan con `validarNombre` de la Tarea 2.

- [ ] **Step 6: Commit**

`git commit -m "feat(app): explorador de archivos del proyecto"`

---

### Task 4: Editor Sora, gramáticas y pestañas

**Files:**
- Create: `scripts/copiar-gramaticas.sh`, `app/textmate/` (configuraciones de lenguaje propias; se recuperan las de `prueba-editores/assets-fuente/textmate/` del historial y se añade una genérica)
- Modify: `app/build.gradle.kts` (tarea `copiarGramaticas` como carpeta generada de assets, como `empaquetarPuente`; dependencias de Sora), `gradle/libs.versions.toml`
- Create: `app/src/main/java/dev/colmenide/app/editor/LenguajeArchivo.kt`, `RegistroTextMate.kt`, `EditorCodigo.kt`
- Create: `app/src/main/java/dev/colmenide/app/espacio/Pestanas.kt`
- Test: `app/src/test/java/dev/colmenide/app/editor/LenguajeArchivoTest.kt`, `GramaticasTest.kt`, `EditorCodigoTest.kt`; `app/src/test/java/dev/colmenide/app/espacio/PestanasTest.kt`

**Interfaces:**
- Produces:
  - `object LenguajeArchivo { fun alcance(nombreArchivo: String): String? }` (extensión o nombre → `scopeName`). Tabla: `py`; `js mjs cjs`; `jsx`; `ts mts cts`; `tsx`; `java`; `c h`; `cpp cc cxx hpp hh hxx`; `rs`; `html htm`; `css`; `scss`; `json`; `jsonc`; `md`; `sh bash zsh`; `toml`; `yml yaml`; `xml svg`; `Makefile makefile mk`; `CMakeLists.txt cmake`; `.env`; `sql`; `ini cfg`; `diff patch`.
  - `object RegistroTextMate { fun asegurar(contexto: Context); fun lenguaje(alcance: String?): Language }` (tema `dark-plus`; sin alcance → lenguaje vacío de Sora).
  - `class EditorCodigo(context: Context) : CodeEditor` (tipo de entrada y salto de cierres del plan 1, `var interceptor: ((CharSequence) -> Boolean)?` que se consulta antes de escribir).
  - `fun debeSaltarCierre(texto: CharSequence, siguiente: Char?, haySeleccion: Boolean): Boolean`.
  - `data class Pestanas(val abiertas: List<String> = emptyList(), val activa: String? = null)` con `abrir(ruta)`, `cerrar(ruta)`, `renombrar(desde, hasta)` (también todo lo que está debajo de una carpeta renombrada), `quitarBajo(ruta)`.

Gramáticas copiadas: `python javascript jsx typescript tsx java c cpp cpp-macro rust html css scss json jsonc markdown shellscript toml yaml xml make cmake dotenv sql ini diff regexp`; temas `dark-plus` y `light-plus`. El guion genera `textmate/languages.json` con el `scopeName` leído de cada gramática.

- [ ] **Step 1: Pruebas que fallan**

`LenguajeArchivoTest`: `main.py`→`source.python`, `App.jsx`→`source.js.jsx`, `CMakeLists.txt`→`source.cmake`, `Makefile`→`source.makefile`, `.env`→`source.dotenv`, `README.MD` (mayúsculas)→`text.html.markdown`, `datos.bin`→`null`.
`GramaticasTest` (lee los assets generados en `app/build/`): todo alcance de la tabla de `LenguajeArchivo` está en `languages.json`, y el `scopeName` de cada archivo de gramática coincide con el de `languages.json`.
`EditorCodigoTest`: los casos de `debeSaltarCierre` del plan 1 (`)` con `)` a la derecha salta; con selección no salta; `a` nunca salta).
`PestanasTest`: `test_abrir_activa_y_no_duplica`, `test_cerrar_activa_la_vecina` (derecha, si no la izquierda, si no `null`), `test_renombrar_carpeta_mueve_pestanas` (`p/src` → `p/lib` cambia `p/src/a.py` a `p/lib/a.py` y conserva la activa), `test_quitar_bajo_cierra_lo_borrado`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.editor.*' --tests 'dev.colmenide.app.espacio.PestanasTest'`

- [ ] **Step 3: Implementar guion, tarea de Gradle, `LenguajeArchivo`, `RegistroTextMate`, `EditorCodigo`, `Pestanas`**

`GramaticasTest` depende de que la tarea `copiarGramaticas` haya corrido: `testDebugUnitTest` depende de ella.

- [ ] **Step 4: Ejecutar y ver que pasan**

- [ ] **Step 5: Commit**

`git commit -m "feat(app): editor Sora con gramáticas y pestañas"`

---

### Task 5: Guardado automático, borradores y conflictos

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/espacio/Borradores.kt`, `GuardadoDocumentos.kt`
- Test: `app/src/test/java/dev/colmenide/app/espacio/BorradoresTest.kt`, `GuardadoDocumentosTest.kt`

**Interfaces:**
- Consumes: `ArchivosDeTexto`, `ArchivoLeido`, `ErrorPuente` (Tarea 1).
- Produces:
  - `data class Borrador(val ruta: String, val base: Long?, val texto: String)`; `class Borradores(carpeta: File)` con `guardar(b: Borrador)`, `leer(ruta): Borrador?`, `borrar(ruta)`, `mover(desde, hasta)` (archivo por ruta: SHA-256 de la ruta en hexadecimal + `.json`; escritura atómica con archivo temporal y `renameTo`).
  - `data class Documento(val ruta: String, val texto: String, val base: Long?, val sucio: Boolean, val guardando: Boolean = false, val conflicto: Boolean = false, val error: String? = null, val recuperado: Boolean = false, val revisionDisco: Int = 0)` — `base` es el `modificado` de la versión del disco en la que se basa el texto; `revisionDisco` sube cada vez que el texto se sustituye por el del disco (el editor lo vuelve a cargar).
  - `sealed interface Apertura { data class Abierto(val documento: Documento); data class NoEditable(val motivo: String) }`
  - `class GuardadoDocumentos(archivos: ArchivosDeTexto, borradores: Borradores, scope: CoroutineScope, retardoBorrador: Duration = 300.milliseconds, retardoGuardado: Duration = 1500.milliseconds)` con `val documentos: StateFlow<Map<String, Documento>>`, `suspend fun abrir(ruta): Apertura`, `fun editar(ruta, texto)`, `suspend fun guardar(ruta)`, `suspend fun guardarTodo()`, `suspend fun cambioExterno(ruta)`, `suspend fun resolver(ruta, conservarMio: Boolean)`, `fun cerrar(ruta)`, `fun renombrado(desde, hasta)`.

Reglas:
- `abrir`: si ya está abierto, lo devuelve. Lee el disco; `texto == null` → `NoEditable("Este archivo no es texto…")`; `ARCHIVO_DEMASIADO_GRANDE` → `NoEditable("…más de 8 MiB…")`. Si hay borrador distinto del disco → documento con el texto del borrador, `sucio = true`, `recuperado = true`, y `conflicto = true` si `borrador.base != modificado` del disco.
- `editar`: actualiza el texto, `sucio = true`; programa el borrador (`retardoBorrador`) y el guardado (`retardoGuardado`), reiniciando la espera con cada cambio.
- `guardar`: escribe con `modificadoEsperado = base` (un guardado a la vez, con `Mutex`). Éxito → `base` nuevo; si el texto no cambió mientras se guardaba, `sucio = false`, `error = null` y se borra el borrador. `CONFLICTO` → `conflicto = true` y no se reintenta hasta `resolver`. Cualquier otro error → `error = <mensaje>`, se conserva el borrador. Con `conflicto = true` no se intenta guardar.
- `cambioExterno`: si no está sucio, vuelve a leer y, si `modificado != base`, sustituye el texto (`revisionDisco + 1`); si está sucio y el disco cambió → `conflicto = true`.
- `resolver(conservarMio = true)` escribe sin `modificadoEsperado`; `false` carga el disco y borra el borrador.

- [ ] **Step 1: Pruebas que fallan** (con un `ArchivosDeTexto` en memoria que puede fallar a voluntad y simular cambios externos; `runTest` con tiempo virtual)

`BorradoresTest`: `test_guardar_leer_borrar`, `test_rutas_con_tildes_y_barras`, `test_mover`.
`GuardadoDocumentosTest`: `test_editar_guarda_tras_el_retardo` (nada escrito a los 1,4 s; escrito a los 1,6 s; `sucio == false`), `test_cada_cambio_reinicia_la_espera`, `test_borrador_antes_del_guardado` (a los 0,35 s hay borrador), `test_borrador_se_recupera_al_reabrir` (borrador previo → `recuperado`, `sucio`, texto del borrador), `test_sin_conexion_conserva_borrador_y_reintenta` (escribir lanza `DESCONECTADO` → `error != null`, borrador intacto; tras `guardarTodo()` con el disco de vuelta → guardado y borrador borrado), `test_conflicto_no_sobrescribe_sin_preguntar` (el disco cambia y luego se edita → `conflicto`, el disco conserva el texto ajeno), `test_resolver_conservando_el_mio` y `test_resolver_usando_el_disco`, `test_cambio_externo_sin_cambios_propios_recarga` (`revisionDisco` sube), `test_cambio_externo_propio_se_ignora` (tras guardar, el aviso del vigilante con el mismo `modificado` no cambia nada), `test_binario_no_se_abre_en_el_editor`, `test_renombrado_mueve_documento_y_borrador`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.espacio.*'`

- [ ] **Step 3: Implementar `Borradores` y `GuardadoDocumentos`**

- [ ] **Step 4: Ejecutar y ver que pasan**

- [ ] **Step 5: Commit**

`git commit -m "feat(app): guardado automático con borradores y conflictos"`

---

### Task 6: Barra de teclas, atajos y buscar/reemplazar

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/teclas/Tecla.kt`, `BarraTeclas.kt`, `Atajos.kt`
- Create: `app/src/main/java/dev/colmenide/app/editor/BarraBuscar.kt`, `AccionesEditor.kt`
- Test: `app/src/test/java/dev/colmenide/app/teclas/AtajosTest.kt`, `app/src/test/java/dev/colmenide/app/editor/BusquedaTest.kt`

**Interfaces:**
- Consumes: `EditorCodigo.interceptor` (Tarea 4).
- Produces (la terminal del plan 5 usa las mismas teclas y modificadores):
  - `sealed interface Tecla { data class Texto(val texto: String); Tab; Esc; Ctrl; Alt; Izquierda; Derecha; Arriba; Abajo; Inicio; Fin; Deshacer; Rehacer }`
  - `data class Modificadores(val ctrl: Boolean = false, val alt: Boolean = false)` con `alternar(t: Tecla): Modificadores` y `val activo: Boolean`; se consumen tras la siguiente tecla.
  - `@Composable fun BarraTeclas(modificadores: Modificadores, alPulsar: (Tecla) -> Unit, mostrarDeshacer: Boolean = true)` (Ctrl/Alt se ven encendidos mientras están activos).
  - `enum class Atajo { DESHACER, REHACER, GUARDAR, BUSCAR, SELECCIONAR_TODO, COPIAR, CORTAR, PEGAR }`; `fun atajoEditor(caracter: Char): Atajo?` (con Ctrl activo: `z`→DESHACER, `Z` o `y`→REHACER, `s`→GUARDAR, `f`→BUSCAR, `a`, `c`, `x`, `v`).
  - `fun validarBusqueda(texto: String, regex: Boolean): String?` (mensaje si la expresión no es válida).
  - `fun EditorCodigo.aplicar(tecla: Tecla)` y `fun EditorCodigo.aplicar(atajo: Atajo, alGuardar: () -> Unit, alBuscar: () -> Unit)` en `AccionesEditor.kt`.
  - `@Composable fun BarraBuscar(editor: EditorCodigo, alCerrar: () -> Unit)`: búsqueda, reemplazo desplegable, «Aa» (distinguir mayúsculas), «.*» (expresión regular), anterior/siguiente, Reemplazar, Reemplazar todo, contador «3 de 12» o «Sin resultados».

- [ ] **Step 1: Pruebas que fallan**

`AtajosTest`: tabla de `atajoEditor` (incluye `'Z'`→REHACER y `'q'`→`null`); `test_ctrl_se_consume_tras_una_tecla`; `test_ctrl_y_alt_a_la_vez`.
`BusquedaTest`: `validarBusqueda("(", regex = true) != null`, `validarBusqueda("(", regex = false) == null`, `validarBusqueda("", true) == null`.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.teclas.*' --tests 'dev.colmenide.app.editor.BusquedaTest'`

- [ ] **Step 3: Implementar teclas, atajos, acciones y la barra de búsqueda**

Acciones en el editor: Tab → `indentOrCommitTab()`; flechas e Inicio/Fin → `moveSelection(...)`; texto → `commitText` (mismo camino que el teclado); Esc → cierra la búsqueda o la ventana de autocompletado; Alt sin efecto en el editor (se consume). La búsqueda usa `editor.searcher` de Sora.

- [ ] **Step 4: Ejecutar y ver que pasan**

- [ ] **Step 5: Commit**

`git commit -m "feat(app): barra de teclas, atajos y buscar/reemplazar"`

---

### Task 7: Espacio de trabajo y APK 0.2.0

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/espacio/EspacioViewModel.kt`, `PantallaEspacio.kt`, `EditoresAbiertos.kt`
- Modify: `app/src/main/java/dev/colmenide/app/MainActivity.kt`, `app/build.gradle.kts` (`versionCode = 3`, `versionName = "0.2.0"`)
- Test: `app/src/test/java/dev/colmenide/app/espacio/EspacioViewModelTest.kt`

**Interfaces:**
- Consumes: todo lo anterior.
- Produces:
  - `class EspacioViewModel(app: Aplicacion)` (uno por Activity) con `fun abrirProyecto(nombre: String)`, `fun cerrarProyecto()`, `val proyecto: StateFlow<String?>`, `val arbol: StateFlow<List<Nodo>>`, `val pestanas: StateFlow<Pestanas>`, `val documentos: StateFlow<Map<String, Documento>>`, `val aviso: StateFlow<String?>`, y acciones `abrirArchivo`, `cerrarPestana`, `activar`, `editar`, `guardar`, `guardarTodo`, `resolver`, `crear(ruta, carpeta)`, `renombrar`, `borrar`, `alternarCarpeta`.
  - Para la prueba: un constructor interno que recibe `CanalPuente`, `ArchivosRemotos`-like y `Borradores`.

- [ ] **Step 1: Prueba que falla**

`EspacioViewModelTest` contra el puente real: `test_al_reconectar_se_vuelve_a_vigilar` (al publicarse un cliente nuevo se llama de nuevo a `archivos.vigilar` y un archivo cambiado en el disco llega a `cambioExterno`), `test_cambiar_de_pestana_guarda_la_anterior`, `test_borrar_carpeta_cierra_sus_pestanas_y_borradores`.

- [ ] **Step 2: Ejecutarla y ver que falla**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest --tests 'dev.colmenide.app.espacio.EspacioViewModelTest'`

- [ ] **Step 3: Implementar `EspacioViewModel`**

Vigila la carpeta del proyecto (`intervalo` 1 s) y vuelve a vigilarla con cada cliente de `canal.clientes`; con cada `archivos.cambio` de su vigilancia refresca el árbol y avisa a `GuardadoDocumentos.cambioExterno` de las rutas abiertas; al reconectar llama a `guardarTodo()`. Al cambiar de pestaña guarda la anterior.

- [ ] **Step 4: Ejecutar y ver que pasa**

- [ ] **Step 5: `EditoresAbiertos` y `PantallaEspacio`**

`EditoresAbiertos` (se recuerda en la pantalla, se libera al salir): un `EditorCodigo` por pestaña abierta, creado con el texto del documento y su lenguaje; cada `ContentChangeEvent` llama a `editar`; cuando sube `revisionDisco` llama a `setText` conservando la línea del cursor. `PantallaEspacio`: barra superior (atrás, nombre del archivo con «●» si no está guardado, Buscar, Deshacer, Rehacer, Guardar, Explorador); fila de pestañas desplazable con «×»; aviso de conflicto («Este archivo cambió fuera del editor.» con «Usar el del disco» y «Conservar el mío»), aviso de recuperación («Se recuperaron cambios que no se habían guardado.») y de error al guardar; el editor; la barra de teclas encima del teclado (`imePadding`, visible con el teclado abierto). Explorador en cajón lateral, o fijo a la izquierda con 700 dp o más de ancho. Al pasar a segundo plano (`ON_STOP`) llama a `guardarTodo()`. Archivos `NoEditable` muestran su motivo en lugar del editor.

- [ ] **Step 6: Compilar, probar y verificar el APK**

Run: `./gradlew --max-workers=1 :app:testDebugUnitTest :app:assembleRelease` y `aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -1`
Expected: BUILD SUCCESSFUL; `versionCode='3' versionName='0.2.0'`

- [ ] **Step 7: Commit**

`git commit -m "feat(app): espacio de trabajo con explorador, pestañas y editor (0.2.0)"`
