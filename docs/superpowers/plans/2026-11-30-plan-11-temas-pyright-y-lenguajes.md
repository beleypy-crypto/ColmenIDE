# Plan 11 — Temas, Pyright «pro» y lenguajes ordenados (ColmenIDE 1.4.0)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que la app se pueda personalizar con temas completos (interfaz, editor y terminal), que el editor de Python use Pyright con una configuración profesional (leer todo el proyecto, anticipar los parámetros, renombrar y buscar usos) y que la pantalla de Lenguajes muestre cada lenguaje con sus complementos.

**Architecture:** El puente gana «complementos» por lenguaje: Pyright se instala con `uv tool install pyright` (la rueda de PyPI ya trae Pyright entero; solo hace falta `node` de `pkg install nodejs-lts`, sin npm) y se arranca como `node …/pyright/dist/langserver.index.js --stdio`. La app elige el motor de tipos (Pyright o Pyrefly) y le pasa la configuración por `workspace/configuration`. Los temas salen de los temas TextMate de `tm-themes` (MIT): del mismo archivo se sacan los colores del editor, los de la interfaz (Material 3) y los de la terminal, con un ajuste de contraste.

**Tech Stack:** Python 3 asyncio (puente), Kotlin + Compose + Sora (app), Pyright 1.1.x (PyPI), Node de Termux.

**Spec:** Petición del dueño (30-11-2026): temas generales (claro, «monospace» → Monokai, «DBS Code» → Dark+/Light+ de VS Code…), editor más inteligente (leer proyectos, importar, anticipar código), Pyright con configuración pro instalado con uv, y Lenguajes ordenado como «Python ›» → lenguaje + complementos.

## Global Constraints

- Rama `ccr-0d27c8dc-0zlqc7`; sin PR. Sin dependencias ni temas GPL. Sin identificadores de modelo en commits ni código.
- Textos en español sencillo. Versión app `versionCode 10`, `versionName "1.4.0"`; puente `VERSION = "0.1.5"`.
- Pyright: instalación `pkg install -y nodejs-lts` + `uv tool install --force pyright`; nunca npm. Arranque `node <tool-dir>/pyright/lib/python*/site-packages/pyright/dist/langserver.index.js --stdio`.
- Configuración de Pyright por `workspace/configuration`: `python.pythonPath` = `.venv/bin/python` si existe; `python.analysis`: `typeCheckingMode` (ajuste, por defecto `standard`), `diagnosticMode` (`workspace` si «Revisar todo el proyecto», si no `openFilesOnly`), `autoImportCompletions: true`, `autoSearchPaths: true`, `useLibraryCodeForTypes: true`; `pyright.disableOrganizeImports: true` (eso lo hace Ruff). `pyproject.toml [tool.pyright]` / `pyrightconfig.json` del proyecto mandan sobre esto (lo hace Pyright solo).
- Motor de tipos por defecto: Pyright; si no está instalado se usa Pyrefly; si ninguno, el aviso de siempre.
- Temas solo con licencia MIT/Apache/OFL; se listan en Licencias. Contraste mínimo de texto 4,5:1 sobre el fondo de la interfaz.

## Review Focus

1. Pyright instalado pero sin `node` (o al revés): «no instalado» claro, y se usa Pyrefly si está.
2. Renombrar un símbolo usado en archivos abiertos con cambios sin guardar y en archivos cerrados: todos quedan bien, sin conflictos falsos, y «deshacer» deshace el cambio del archivo abierto de una vez.
3. Cambiar de tema con archivos y terminal abiertos: todo cambia de color sin reabrir nada.
4. Un tema de terceros con colores raros (sin `button.background`, fondo casi igual al texto): la interfaz se sigue leyendo.
5. «Revisar todo el proyecto» en un proyecto con `.venv` grande: no salen problemas de `.venv`.

---

### Task 1: Puente — complementos y Pyright

**Files:** `puente/src/puente/paquetes.py`, `puente/src/puente/lsp.py`, `puente/src/puente/__init__.py`; tests `puente/tests/test_paquetes.py`, `puente/tests/test_lsp.py`.

**Interfaces (produce):**
- `paquetes.catalogo` → `{"lenguajes": [{id, paquetes, instalado, version, tamano_kib, complementos: [{id, instalado, version}]}]}`; lenguajes `python, javascript, java, cpp, rust`; complementos de `python`: `pyright`, `ruff`, `pyrefly`.
- `paquetes.instalar|quitar {complemento}` (además de `{lenguaje}`) → `{sesion_id}`. Pyright: instalar = `pkg install -y … nodejs-lts && uv tool install --force pyright`; quitar = `uv tool uninstall pyright`. Ruff/Pyrefly: `pkg`.
- `lsp.comandos_por_defecto()` gana `"pyright": [node, js, "--stdio"]` o `None`; `ruta_pyright() -> Path | None` busca en `UV_TOOL_DIR` o `$XDG_DATA_HOME/uv/tools` o `~/.local/share/uv/tools`.

- [ ] Pruebas que fallan (catálogo con complementos, versión de Pyright leída de `dist/package.json`, «no instalado» sin node, comando de instalar/quitar complemento, `COMPLEMENTO_DESCONOCIDO`); implementar; `pytest -q` verde; commit.

### Task 2: App — Lenguajes con complementos

**Files:** `lenguajes/Lenguajes.kt`, `lenguajes/LenguajesViewModel.kt`, `lenguajes/PantallaLenguajes.kt`; tests `lenguajes/*Test.kt`, `HumoTest.kt`.

**Interfaces:** `data class Complemento(id, nombre, descripcion, instalado, version, aproximadoMb)`; `Lenguaje.complementos: List<Complemento>`; `Lenguajes.instalarComplemento(id)`, `quitarComplemento(id)`; `LenguajesViewModel.instalar(id, complemento: Boolean = false)`. Pantalla: lista «Python ›»; el detalle muestra «Lenguaje» con su botón y «Complementos» con el suyo cada uno.

- [ ] Pruebas que fallan → implementar → verde → commit.

### Task 3: Pyright como motor de tipos con configuración pro

**Files:** `lsp/AyudaPython.kt`, `lsp/Paquetes.kt`, `Ajustes.kt`, `ajustes/PantallaAjustes.kt`, `espacio/EspacioViewModel.kt`; tests `lsp/AyudaPythonTest.kt`, `lsp/AyudaPythonRealTest.kt` (Pyright real con `COLMENIDE_PREFIJO_LSP`), `lsp/PaquetesTest.kt`, `AjustesTest`.

**Interfaces:** `enum class MotorTipos { PYRIGHT, PYREFLY }`; `data class OpcionesPython(motor, nivel: String = "standard", todoElProyecto: Boolean = true)`; `AyudaPython(…, opciones: () -> OpcionesPython)`; `AyudaPython.motor: StateFlow<String?>`; `moduloFaltante` reconoce `reportMissingImports` / `reportMissingModuleSource`.

- [ ] Pruebas que fallan (respuesta a `workspace/configuration` por sección; Pyright no instalado → Pyrefly; diagnósticos de archivos no abiertos en modo proyecto; `.venv` fuera) → implementar → verde → commit.

### Task 4: Anticipar — ayuda de parámetros mientras se escribe

**Files:** `lsp/AyudaPython.kt` (`firma`), `editor/Firmas.kt` (puras), `espacio/PantallaEspacio.kt` (barra de firma).

**Interfaces:** `data class Firma(etiqueta: String, parametros: List<IntRange>, activo: Int, documentacion: String?)`; `fun dentroDeLlamada(lineaHastaCursor: String): Boolean`; `suspend fun AyudaPython.firma(ruta, linea, columna, texto): Firma?`.

- [ ] Pruebas que fallan → implementar → verde → commit.

### Task 5: Todo el proyecto — usos, renombrar, símbolos del proyecto, problemas del proyecto

**Files:** `lsp/AyudaPython.kt` (`usos`, `renombrar`, `simbolosProyecto`), `editor/Ediciones.kt` (`aplicarEnTexto`), `espacio/EspacioViewModel.kt` (`aplicarCambiosProyecto`), `espacio/DialogosNavegacion.kt`, `espacio/PantallaEspacio.kt`, `teclas/AtajosGlobales.kt` (Mayús+F12, F2, Ctrl+T).

**Interfaces:** `suspend fun usos(...): List<Ubicacion.EnProyecto>`; `suspend fun renombrar(...): Map<String, List<EdicionTexto>>?`; `suspend fun simbolosProyecto(consulta): List<SimboloProyecto>`; `fun aplicarEnTexto(texto: String, ediciones: List<EdicionTexto>): String`; `suspend fun EspacioViewModel.aplicarCambiosProyecto(cambios, abiertos: (String) -> Boolean): Result<Int>`.

- [ ] Pruebas que fallan → implementar → verde → commit.

### Task 6: Temas generales y letra del editor

**Files:** `scripts/copiar-gramaticas.sh` (temas + tema Colmena generado + Fira Code), `ui/Temas.kt` (catálogo y derivación), `ui/Tema.kt`, `editor/RegistroTextMate.kt`, `terminal/MotorTerminal.kt` (colores), `Ajustes.kt`, `ajustes/PantallaAjustes.kt`, `ajustes/Licencias.kt`, `MainActivity.kt`.

**Interfaces:** `data class TemaApp(id, nombre, oscuro, archivo)`; `val TEMAS: List<TemaApp>`; `fun esquemaDe(colores: Map<String, Color>, oscuro): EsquemaTema` (Material + Paleta + terminal) con contraste ≥ 4,5:1; `Ajustes.temaApp`, `temaEditor` (`"igual"` por defecto), `letraEditor`.

- [ ] Pruebas que fallan (todos los temas incluidos cargan y cumplen contraste; tema raro sin colores se lee) → implementar → verde → commit.

### Task 7: Entrega 1.4.0

- [ ] Versiones, lista de comprobación (sección 12), hoja de ruta, suites completas, APK, revisión final, arreglos, push, entrega.
