# Plan 10 — Moverse por el proyecto (ColmenIDE 1.3.0)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que moverse por un proyecto sea tan rápido como en un IDE de escritorio: buscar (y reemplazar) en todos los archivos, abrir un archivo escribiendo su nombre, ver la lista de funciones y clases, tocar un error de la terminal para ir a la línea y usar atajos de un teclado físico.

**Architecture:** El puente gana un módulo `busqueda.py` (`archivos.buscar`, `archivos.indice`, `archivos.reemplazar`) que recorre el proyecto en un hilo, sin seguir enlaces y saltando las carpetas de `vigilante.IGNORADAS`. La app añade funciones puras (puntuar rutas, sacar ubicaciones de un texto de terminal, símbolos sencillos, comentar líneas, traducir teclas a atajos) con sus pruebas, y las conecta en `PantallaEspacio` con diálogos nuevos. Los atajos de teclado físico pasan por `MainActivity.dispatchKeyEvent` a un receptor que registra la pantalla del espacio.

**Tech Stack:** Python 3 asyncio (puente), Kotlin + Compose + Sora (app), pytest, JUnit/Robolectric.

**Spec:** Petición del dueño «Empieza a mejorarla» sobre la recomendación de la 1.3 (navegación) dada en esta conversación; `docs/superpowers/plans/2026-11-24-hoja-de-ruta.md`.

## Global Constraints

- Rama `ccr-0d27c8dc-0zlqc7`; sin PR. Sin dependencias GPL. Sin identificadores de modelo en commits ni código.
- Textos de la interfaz en español sencillo.
- Versión: app `versionCode 9`, `versionName "1.3.0"`; puente `VERSION = "0.1.4"`.
- Posiciones que llegan a la app: línea 0-based y columna en unidades UTF-16 (las de Sora).
- Rutas en el protocolo: relativas a `~/proyectos` (como el resto de `archivos.*`).
- `archivos.buscar`: máximo 500 resultados por defecto (`limite`, tope 2000); salta archivos de más de 1 MiB, binarios (NUL en los primeros 8 KiB o no UTF-8) y las carpetas de `IGNORADAS`; no sigue enlaces simbólicos. Texto de cada resultado recortado a 200 caracteres.
- `archivos.indice`: máximo 5000 rutas por defecto (`limite`, tope 20000).
- `archivos.reemplazar`: escribe cada archivo de forma atómica (temporal + `os.replace`), conserva los permisos y no toca archivos sin coincidencias. En modo regex el reemplazo usa la sintaxis de Python (`\1`, `\g<nombre>`); fuera de regex es literal.
- Atajos de teclado físico: si el foco está en la terminal, solo se atienden los atajos con Mayús o teclas F y Ctrl+` (Ctrl+letra es de bash).

## Review Focus

1. Búsqueda con emoji o acentos antes de la coincidencia: la columna debe caer justo en la palabra en Sora (UTF-16), no unas letras antes o después.
2. Reemplazar en varios archivos con un archivo abierto y sin guardar: se guarda antes y la pestaña muestra el texto nuevo, sin conflicto falso.
3. Tocar una línea de la terminal con una ruta absoluta de Termux (`/data/data/com.termux/files/home/proyectos/demo/main.py`) o de otro proyecto: abre el archivo correcto o no hace nada, nunca abre una ruta fuera del proyecto.
4. Ctrl+W / Ctrl+P / Ctrl+F en la terminal siguen llegando a bash.
5. Expresión regular mal escrita o texto vacío en la búsqueda del proyecto: mensaje claro, sin cuelgue.

---

### Task 1: Puente — buscar, índice y reemplazar

**Files:**
- Create: `puente/src/puente/busqueda.py`
- Modify: `puente/src/puente/servidor.py` (registrar el módulo), `puente/src/puente/__init__.py` (0.1.4)
- Test: `puente/tests/test_busqueda.py`

**Interfaces:**
- Produces (protocolo):
  - `archivos.buscar {ruta, texto, mayusculas?=false, palabra?=false, regex?=false, limite?=500}` → `{resultados: [{ruta, linea, columna, largo, texto}], truncado: bool}`; `linea` 0-based, `columna`/`largo` UTF-16.
  - `archivos.indice {ruta, limite?=5000}` → `{archivos: [ruta], truncado: bool}` ordenadas.
  - `archivos.reemplazar {ruta, texto, reemplazo, mayusculas?, palabra?, regex?}` → `{archivos: [{ruta, cambios, modificado}], total}`.
  - Errores: `PARAMS_INVALIDOS` (texto vacío, regex no válida: «La expresión regular no es válida.»), `NO_EXISTE`, `NO_ES_CARPETA`.

- [ ] **Step 1: Pruebas que fallan** — `test_buscar_encuentra_con_columna_utf16` (línea `"😀 x = hola"`, buscar `hola` → columna 7, largo 4), `test_buscar_mayusculas_y_palabra`, `test_buscar_regex` y `test_regex_invalida`, `test_buscar_salta_ignoradas_binarios_grandes_y_enlaces`, `test_buscar_limite_y_truncado`, `test_texto_vacio_es_invalido`, `test_indice_ordenado_y_sin_ignoradas`, `test_reemplazar_literal_y_regex` (grupos `\1`), `test_reemplazar_conserva_permisos_y_no_toca_otros`, `test_ruta_fuera_de_la_raiz`.
- [ ] **Step 2:** `../venv/bin/pytest -q tests/test_busqueda.py` → FAIL (método desconocido).
- [ ] **Step 3:** Implementar `busqueda.py` con `registrar(servidor)` usando la misma resolución de rutas que `archivos.py` y `asyncio.to_thread`.
- [ ] **Step 4:** `pytest -q` completo → todo verde.
- [ ] **Step 5:** Commit.

### Task 2: App — cliente de búsqueda y abrir por nombre

**Files:**
- Modify: `app/src/main/java/dev/colmenide/app/archivos/ArchivosRemotos.kt`
- Create: `app/src/main/java/dev/colmenide/app/espacio/AbrirRapido.kt` (puntuación)
- Test: `app/src/test/java/dev/colmenide/app/archivos/ArchivosRemotosTest.kt`, `app/src/test/java/dev/colmenide/app/espacio/AbrirRapidoTest.kt`

**Interfaces:**
- Produces: `data class Resultado(val ruta: String, val linea: Int, val columna: Int, val largo: Int, val texto: String)`; `data class Busqueda(val resultados: List<Resultado>, val truncado: Boolean)`; `data class OpcionesBusqueda(val mayusculas: Boolean = false, val palabra: Boolean = false, val regex: Boolean = false)`; `ArchivosRemotos.buscar(ruta, texto, opciones): Busqueda`, `indice(ruta): List<String>`, `reemplazar(ruta, texto, reemplazo, opciones): Int` (total).
- Produces: `fun puntuarRuta(consulta: String, ruta: String): Int?` (null = no casa; subsecuencia sin distinguir mayúsculas; más puntos por letras seguidas, por casar en el nombre del archivo y por empezar palabra) y `fun filtrarRutas(consulta: String, rutas: List<String>, maximo: Int = 50): List<String>` (consulta vacía → las primeras `maximo` en orden; si no, por puntuación y luego por ruta más corta).

- [ ] **Step 1: Pruebas que fallan** — contra el puente real: `test_buscar_indice_y_reemplazar`; puras: `test_subsecuencia`, `test_el_nombre_gana_a_la_carpeta` (`"main"` → `demo/main.py` antes que `demo/main_tools/x.py`), `test_no_casa_devuelve_null`, `test_consulta_vacia`.
- [ ] **Step 2:** Ejecutar → FAIL. **Step 3:** Implementar. **Step 4:** PASS. **Step 5:** Commit.

### Task 3: Ubicaciones en la terminal

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/terminal/Ubicaciones.kt`
- Modify: `terminal/MotorTerminal.kt` (`fun linea(fila: Int): String`), `terminal/VistaTerminal.kt` (toque → `alTocarLinea: ((String) -> Boolean)?`), `terminal/PanelTerminales.kt`, `espacio/PantallaEspacio.kt`
- Test: `app/src/test/java/dev/colmenide/app/terminal/UbicacionesTest.kt`, `MotorTerminalTest.kt`

**Interfaces:**
- Produces: `data class UbicacionTexto(val ruta: String, val linea: Int /*1-based*/, val columna: Int? /*1-based*/)`; `fun ubicacionEn(texto: String): UbicacionTexto?` reconoce `File "x.py", line 12`, `x.py:12:5` / `x.py:12` (gcc, ruff, tsc, node `at f (/a/x.js:3:5)`), `--> src/main.rs:3:5` (rustc), `X.java:12: error`; `fun rutaEnProyecto(ruta: String, proyecto: String): String?` → ruta relativa a `~/proyectos` (`proyecto/…`) o `null` si sale del proyecto (`..`, otro proyecto, absoluta ajena). Absolutas que contienen `/proyectos/<proyecto>/` se recortan.
- `MotorTerminal.linea(fila)`: texto de la fila (fila 0 = primera de la pantalla; negativas = historial).

- [ ] **Step 1: Pruebas que fallan** — cada patrón; ruta con espacios en el traceback; `rutaEnProyecto` con relativa, absoluta de Termux, `../otro`, otro proyecto; `MotorTerminalTest.test_linea_de_una_fila`.
- [ ] **Step 2:** FAIL. **Step 3:** Implementar; en `VistaTerminal.onSingleTapUp` calcular la fila con `(y / renderizador.fontLineSpacing) + filaSuperior` y, si `alTocarLinea` la consume, no abrir el teclado. En `PantallaEspacio`: si la ruta existe en el árbol/índice, abrirla y llevar el cursor (`irA`); si no, aviso «No encuentro ese archivo en el proyecto.». **Step 4:** PASS. **Step 5:** Commit.

### Task 4: Símbolos del archivo y comentar líneas

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/editor/Simbolos.kt`, `app/src/main/java/dev/colmenide/app/editor/Comentarios.kt`
- Modify: `lsp/AyudaPython.kt` (`simbolos`), `espacio/PantallaEspacio.kt` (diálogo «Funciones y clases» + menú)
- Test: `editor/SimbolosTest.kt`, `editor/ComentariosTest.kt` (Robolectric para aplicar al editor), `lsp/AyudaPythonTest.kt`

**Interfaces:**
- Produces: `data class Simbolo(val nombre: String, val tipo: String /*"función", "clase", "método", …*/, val linea: Int, val columna: Int, val nivel: Int)`; `fun simbolosSencillos(texto: String, extension: String): List<Simbolo>` (py, js/ts, java, kt, c/cpp/h, rs) por expresiones regulares; `suspend fun AyudaPython.simbolos(ruta, texto): List<Simbolo>?` con `textDocument/documentSymbol` (jerárquico o plano), `null` si Pyrefly no está.
- Produces: `fun prefijoComentario(ruta: String): String?` (`#` py/sh/toml/yaml, `//` js/ts/java/kt/c/cpp/rs/go, null si no se sabe); `fun alternarComentario(lineas: List<String>, prefijo: String): List<String>` (si todas las no vacías están comentadas, quita; si no, pone el prefijo en la sangría mínima; las vacías no se tocan); `fun EditorCodigo.alternarComentario(prefijo: String)` en un solo deshacer.

- [ ] **Step 1: Pruebas que fallan**; **2** FAIL; **3** implementar; **4** PASS; **5** commit.

### Task 5: Búsqueda en el proyecto y abrir por nombre en pantalla

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/espacio/DialogosNavegacion.kt` (`DialogoBuscarProyecto`, `DialogoAbrirRapido`, `DialogoSimbolos`)
- Modify: `espacio/EspacioViewModel.kt` (`buscarEnProyecto`, `indiceProyecto`, `reemplazarEnProyecto`), `espacio/PantallaEspacio.kt` (menú: «Buscar en el proyecto», «Abrir archivo por nombre», «Funciones y clases»)
- Test: `espacio/EspacioViewModelTest.kt`

**Interfaces:**
- Consumes: Task 2 (`buscar`, `indice`, `reemplazar`, `filtrarRutas`), Task 4 (`Simbolo`).
- Produces: `suspend fun EspacioViewModel.buscarEnProyecto(texto, opciones): Busqueda?` (null + aviso si falla), `suspend fun indiceProyecto(): List<String>`, `suspend fun reemplazarEnProyecto(texto, reemplazo, opciones): Int?` — guarda todo antes y vuelve a leer del disco los documentos abiertos sin cambios.

- [ ] **Step 1: Pruebas que fallan** — `test_reemplazar_guarda_antes_y_recarga_abiertos` (documento abierto con cambios sin guardar → tras reemplazar, el documento tiene el texto reemplazado y no está en conflicto), `test_buscar_en_proyecto_devuelve_rutas_del_proyecto`.
- [ ] **Step 2** FAIL; **3** implementar; **4** PASS; **5** commit.

### Task 6: Atajos de teclado físico

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/teclas/AtajosGlobales.kt`
- Modify: `MainActivity.kt` (`dispatchKeyEvent`), `espacio/PantallaEspacio.kt` (registrar receptor)
- Test: `teclas/AtajosGlobalesTest.kt`

**Interfaces:**
- Produces: `enum class AtajoGlobal { GUARDAR, ABRIR_RAPIDO, BUSCAR, BUSCAR_PROYECTO, SIMBOLOS, CERRAR_PESTANA, SIGUIENTE_PESTANA, ANTERIOR_PESTANA, DEFINICION, COMENTAR, EJECUTAR, TERMINAL }`; `fun atajoGlobal(codigo: Int, ctrl: Boolean, mayus: Boolean, alt: Boolean, enTerminal: Boolean): AtajoGlobal?` — Ctrl+S, Ctrl+P, Ctrl+F, Ctrl+Mayús+F, Ctrl+Mayús+O, Ctrl+W, Ctrl+Tab, Ctrl+Mayús+Tab, F12, Ctrl+/, F5 y Ctrl+Enter, Ctrl+`; `object ReceptorAtajos { var receptor: ((AtajoGlobal) -> Boolean)? }`.
- `Pestanas.siguiente(paso: Int): String?` si hace falta.

- [ ] **Step 1: Pruebas que fallan** — cada combinación; `test_en_la_terminal_ctrl_letra_es_de_bash` (Ctrl+W/P/F/S con `enTerminal` → null; Ctrl+Mayús+F y F5 sí); repetición de tecla ignorada (en `MainActivity`).
- [ ] **Step 2** FAIL; **3** implementar; **4** PASS; **5** commit.

### Task 7: Entrega 1.3.0

**Files:** `app/build.gradle.kts`, `docs/pruebas/2026-11-24-prueba-de-colmenide-1.0.md` (sección 11), `docs/superpowers/plans/2026-11-24-hoja-de-ruta.md` (fila 10).

- [ ] Subir versiones, lista de comprobación de la 1.3, pruebas completas de app y puente, APK de release, commit y push.

**Fuera de esta versión (para la siguiente):** pantalla dividida con dos editores.
