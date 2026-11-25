# Plan 9: editor de Python completo (Pyrefly + Ruff, sin Node ni npm)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que escribir Python en ColmenIDE sea como en un IDE: sugerencias (con auto-import),
errores y paquetes que faltan, arreglos rápidos, formato, información y definición, todo
instalable con `pkg` y sin npm.

**Architecture:** Se sustituye Pyright (Node + npm, que falló al instalarse en Termux) por
**Pyrefly 1.5** (servidor de tipos nativo, paquete `pyrefly` de Termux) junto a **Ruff** (lint,
formato, orden de imports). Ambos hablan LSP por el canal del plan 8. La app reinicia Pyrefly
cuando cambia el `.venv` (comprobado: un Pyrefly ya en marcha no ve los paquetes instalados
después), aplica las ediciones de auto-import de cada sugerencia y ofrece, para cada problema,
los arreglos de ambos servidores más «Instalar el paquete» cuando falta un módulo.

**Tech Stack:** el de los planes 4–8. En Termux: `pkg install pyrefly ruff` (ambos en
termux-packages: pyrefly 1.5.0, ruff 0.17.x).

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md` y las peticiones del
dueño del 2026-11-25 («npm no funciona bien en Termux», «el editor es bruto: no predice, no lee
paquetes», «investiga cómo quedaría el editor completo»).

## Global Constraints

- Todo lo de los planes 3–8 sigue vigente.
- Hechos comprobados con los servidores reales (Pyrefly 1.5.0 y Ruff 0.16): Pyrefly publica diagnósticos (`textDocument/publishDiagnostics`), detecta `.venv/pyvenv.cfg` solo, sus sugerencias traen `additionalTextEdits` con el `import`, ofrece palabras clave, `hover`, `definition` y `codeAction` (`edit.changes`); los diagnósticos de hint (severidad 4, p. ej. «Import may be unused») duplican a Ruff y se ocultan. Ruff da `codeAction` (quickfix, `source.organizeImports`, `source.fixAll`) y `textDocument/formatting`. Un Pyrefly en marcha **no** ve un paquete instalado después: hay que reiniciarlo.
- Catálogo: «Ayuda para Python» = `pyrefly`, `ruff` (≈ 80 MB); ya no lleva Node ni npm (JavaScript conserva `nodejs-lts` y `npm`).
- Instalar un paquete de Python siempre con **uv**: proyecto de uv → `uv add <paquete>`; si no → `uv pip install <paquete>` tras crear `.venv`. El nombre se valida (`[A-Za-z0-9][A-Za-z0-9._-]*`) y se pasa con `comillas()`.
- Servidores LSP: lista cerrada `pyrefly lsp` y `ruff server`; máximo 6 vivos; cada uno pertenece a su conexión.

## Review Focus

1. **Paquete instalado con ▶/uv y el editor sigue marcándolo como faltante**: se reinicia Pyrefly cuando cambia la huella del `.venv`. Prueba `test_reinicia_pyrefly_si_cambia_el_entorno` (T2).
2. **Ediciones de auto-import**: se aplican juntas y en orden inverso; deshacer las revierte de una vez. Prueba `test_aplicar_ediciones_en_orden_inverso` (T2).
3. **Nombre de paquete malicioso o raro** (viene del texto del archivo o de lo que teclea la persona): nunca llega al shell sin validar y sin comillas. Prueba `test_nombre_de_paquete_se_valida` (T3).
4. **Servidor que no responde a codeAction/hover/formatting**: tiempo máximo y mensaje claro, sin colgar la pantalla. Prueba `test_acciones_sin_servidor_avisan` (T3).
5. **Proyecto sin `.venv` o sin uv**: no se rompe; el aviso dice qué hacer. Prueba `test_sin_venv_ni_uv_no_rompe` (T2).

---

### Task 1: Puente con Pyrefly + Ruff

**Files:** `puente/src/puente/paquetes.py`, `lsp.py`, `servidor.py` (quitar `comando_npm`, `dir_node_modules`), `__init__.py` (0.1.3), `puente/README.md`; tests `test_paquetes.py`, `test_lsp.py`.

**Interfaces (Produces):**
- `paquetes.catalogo`: `ayuda-python` → `paquetes ["pyrefly","ruff"]`, `version "Pyrefly X · Ruff Y"`; instalar = `pkg install … pyrefly ruff`; quitar = `pkg uninstall … pyrefly ruff`.
- `lsp.iniciar {servidor: "pyrefly"|"ruff"}`; `pyrefly` → `[<pyrefly>, "lsp"]`, `ruff` → `[<ruff>, "server"]`.

- [ ] Pruebas que fallan: `test_catalogo_ayuda_python` (sin npm), `test_instalar_ayuda_python_usa_pkg`, `test_quitar_ayuda_python`, `test_comandos_por_defecto` (pyrefly y ruff).
- [ ] Implementar; `pytest -q` en verde. Commit `feat(puente): ayuda para Python con Pyrefly y Ruff (sin Node)`.

### Task 2: AyudaPython con Pyrefly

**Files:** `lsp/AyudaPython.kt`, `lsp/ClienteLsp.kt`, `editor/LenguajeConAyuda.kt`, `espacio/EditoresAbiertos.kt`, `espacio/EspacioViewModel.kt`, `proyectos/*`, `PuenteDePrueba.kt` (servidores falsos pyrefly/ruff); tests `lsp/AyudaPythonTest.kt`, `editor/LenguajeConAyudaTest.kt`, `editor/EdicionesTest.kt`, `espacio/EspacioAyudaTest.kt`.

**Interfaces (Produces):**
- `data class EdicionTexto(linea, columna, lineaFin, columnaFin, texto)`; `Sugerencia.ediciones: List<EdicionTexto>` (de `additionalTextEdits` y `textEdit`).
- `fun aplicarEdiciones(texto: Content, ediciones: List<EdicionTexto>)`: en orden inverso, en un solo bloque deshacible.
- `class ItemSugerencia : CompletionItem` que, al elegirse, inserta y aplica las ediciones extra.
- `AyudaPython.refrescarEntorno()` reinicia Pyrefly si cambió la huella de `.venv` (mtime de `pyvenv.cfg` y de `site-packages`).
- Diagnósticos: se descartan los de severidad 4; `Diagnostico.codigo`, `Diagnostico.crudo`.
- `EspacioViewModel.asegurarEntorno()`: tras abrir un `.py` en un proyecto sin `.venv`, lanza `uv venv` (en silencio).
- Disparadores: con prefijo, tras «.», y en `import ` / `from X import ` sin prefijo.

- [ ] Pruebas que fallan y luego implementar. Commit `feat(app): ayuda de Python con Pyrefly, auto-import y entorno`.

### Task 3: Arreglos, paquetes que faltan, formato

**Files:** `lsp/AyudaPython.kt` (acciones), create `lsp/Paquetes.kt`, `espacio/PantallaEspacio.kt` (diálogos y menú); tests `lsp/PaquetesTest.kt`, `lsp/AyudaPythonTest.kt`, `HumoTest`.

**Interfaces (Produces):**
- `data class Accion(titulo: String, ediciones: List<EdicionTexto>, preferida: Boolean)`; `suspend fun AyudaPython.acciones(ruta, d: Diagnostico): List<Accion>` (Pyrefly y Ruff).
- `suspend fun formatear(ruta)`, `ordenarImports(ruta)`, `arreglarTodo(ruta)` → ediciones del texto del documento.
- `fun moduloFaltante(d: Diagnostico): String?`; `fun nombreDePaquete(modulo: String): String` (cv2→opencv-python, PIL→pillow, yaml→pyyaml, sklearn→scikit-learn, bs4→beautifulsoup4…); `fun nombreValido(n: String): Boolean`; `fun planInstalarPaquete(archivos: Set<String>, pyproject: String?, paquete: String): PlanEjecucion`.

- [ ] Pruebas que fallan y luego implementar. Commit `feat(app): arreglos rápidos, instalar paquetes y formato de Python`.

### Task 4: Información y definición

`AyudaPython.informacion(ruta, linea, columna): String?` (hover de Pyrefly), `definicion(...)`: `Ubicacion(ruta relativa, linea, columna)?`; menú «Información del símbolo» y «Ir a la definición» (si está fuera del proyecto, se dice dónde). Palabras clave y funciones básicas de Python cuando no hay servidor (`PalabrasPython`).

- [ ] Pruebas, implementación, commit `feat(app): información, definición y palabras clave`.

### Task 5: Salida de instalación visible

`LenguajesViewModel` conserva la salida del proceso si falla (`salidaFallida`); `PantallaLenguajes` la muestra en un bloque «Ver salida».

- [ ] Prueba `test_conserva_la_salida_si_falla`, implementación, commit `feat(app): ver por qué falla instalar un lenguaje`.

### Task 6: Entrega 1.2.0

`versionCode = 8`, `versionName = "1.2.0"`; sección 10 de la lista de comprobación; todas las pruebas; APK; revisión final.
