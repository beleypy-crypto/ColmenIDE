# Plan 8: ayuda para Python (Pyright + Ruff) y entornos con uv

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Al escribir Python, ColmenIDE sugiere código (Pyright) y subraya errores
(Pyright y Ruff); cada proyecto de Python tiene su `.venv`, creado y usado por
defecto, y sus paquetes se instalan con **uv**.

**Architecture:** El puente gana un canal LSP genérico (`lsp.iniciar/enviar/detener`,
evento `lsp.mensaje`) que lanza servidores de una lista cerrada (`pyright`, `ruff`)
con tuberías y reenvía cada mensaje JSON-RPC. La app tiene un cliente LSP mínimo
(`ClienteLsp`) y un gestor por proyecto (`AyudaPython`) que abre/sincroniza los
`.py`, pide sugerencias y junta los diagnósticos. Sora los muestra: el lenguaje
TextMate se envuelve para pedir sugerencias a Pyright, y los diagnósticos se
pintan como subrayados con su mensaje. Python usa uv: `uv run`/`uv sync` en
proyectos con `pyproject.toml`, `uv venv` + `uv pip install` en los demás, y las
terminales nuevas activan `.venv`.

**Tech Stack:** el de los planes 4–7. En Termux: `uv` y `ruff` (paquetes de `pkg`),
`pyright` (npm, sobre `nodejs-lts` + `npm`).

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md` (§6.4 ▶ Ejecutar,
§6.5 paquetes; el canal LSP estaba previsto como ampliación) y las peticiones del
dueño del 2026-11-24/25: «predicción de código y lint de errores (pyright y ruff)»,
«venv por defecto» y «que los paquetes se instalen con uv».

## Global Constraints

- Todo lo de los planes 3–7 sigue vigente (token, sin GPL, textos en español claro).
- Instalación en Termux (comprobado en termux-packages): `uv` 0.13.x y `ruff` 0.17.x son paquetes de `pkg`; `pyright` no lo es → `npm install -g pyright`. Desde nodejs-lts 24.13, **npm va aparte** (`pkg install npm`).
- Catálogo: Python = `python`, `uv`; JavaScript = `nodejs-lts`, `npm`; nuevo **«Ayuda para Python»** (id `ayuda-python`) = `ruff`, `nodejs-lts`, `npm` + npm global `pyright` (≈ 120 MB). Quitar la ayuda quita `pyright` y `ruff`, no Node.
- uv en Android solo puede usar el Python de Termux: toda sesión del puente lleva `UV_PYTHON_DOWNLOADS=never` y `UV_PYTHON_PREFERENCE=only-system` (si el usuario no los fijó ya).
- Servidores LSP: `pyright` = `node $PREFIX/lib/node_modules/pyright/langserver.index.js --stdio`; `ruff` = `ruff server`. Pertenecen a la conexión que los arrancó: si se cierra, se matan. Máximo 6 vivos.
- Pyright usa el `.venv` del proyecto: la app responde `workspace/configuration` con `python.pythonPath = <proyecto>/.venv/bin/python` si existe, y avisa `workspace/didChangeConfiguration` cuando termina un proceso del proyecto (▶, uv).
- Sin ayuda instalada todo sigue como antes (sugerencias por palabras del archivo) y se avisa una vez por proyecto de cómo instalarla.

## Review Focus

1. **Orden de los mensajes LSP**: `didChange` siempre llega antes que la petición de sugerencias que lo usa. Prueba `test_enviar_respeta_el_orden` (Tarea 2) y `test_sugerencias_ven_el_ultimo_texto` (Tarea 4).
2. **Servidor que muere o no está instalado**: `NO_INSTALADO` se explica; si se cae, el editor sigue funcionando y se puede reintentar. Pruebas `test_no_instalado`, `test_servidor_que_muere_avisa` (Tarea 2) y `test_sin_servidores_no_rompe` (Tarea 4).
3. **Rutas con espacios o acentos** en URIs `file://` (ida y vuelta). Prueba `test_uri_ida_y_vuelta` (Tarea 4).
4. **Proyecto Python sin uv instalado**: ▶ explica cómo instalarlo en vez de «command not found». Prueba `test_python_sin_uv_explica` (Tarea 3).
5. **Diagnósticos viejos tras editar** (posiciones fuera del texto): se recortan, nunca cierran la app. Prueba `test_diagnostico_fuera_de_rango` (Tarea 5).

---

### Task 1: Puente — uv, activar `.venv` y catálogo

**Files:** `puente/src/puente/sesiones.py`, `paquetes.py`, `servidor.py` (Config `dir_node_modules`, `comando_npm`), `__init__.py` (0.1.2), `puente/README.md`; tests `test_sesiones.py`, `test_paquetes.py`.

**Interfaces (Produces):**
- `sesiones.abrir` acepta `activar_venv: bool` (solo terminales): si existe `<cwd>/.venv/bin/activate`, escribe `source .venv/bin/activate` + salto de línea al empezar.
- Toda sesión: `UV_PYTHON_DOWNLOADS=never`, `UV_PYTHON_PREFERENCE=only-system` salvo que ya existan.
- `paquetes.catalogo`: entradas `python` (`python`,`uv`), `javascript` (`nodejs-lts`,`npm`), `ayuda-python` (`ruff`,`nodejs-lts`,`npm`,`npm:pyright`): instalado si están los de `pkg` y `<dir_node_modules>/pyright/package.json`; versión `Pyright X · Ruff Y`.
- `paquetes.instalar("ayuda-python")` → `pkg install … ruff nodejs-lts npm && npm install -g pyright`; `quitar` → `npm uninstall -g pyright; pkg uninstall … ruff`.

- [ ] Pruebas que fallan: `test_terminal_activa_venv`, `test_terminal_sin_venv_no_escribe`, `test_sesion_lleva_variables_de_uv`, `test_catalogo_ayuda_python`, `test_instalar_ayuda_python_usa_npm`, `test_quitar_ayuda_python_no_quita_node`.
- [ ] Implementar; `pytest -q` en verde. Commit `feat(puente): uv por defecto, activar .venv y ayuda para Python`.

### Task 2: Puente — canal LSP

**Files:** create `puente/src/puente/lsp.py`; modify `servidor.py` (registrar; Config `comandos_lsp: dict[str, list[str]] | None`), `puente/README.md`; test `puente/tests/test_lsp.py` (servidor LSP falso en Python).

**Interfaces (Produces):**
- `lsp.iniciar {servidor, proyecto}` → `{lsp_id, ruta}` (`ruta`: carpeta absoluta real del proyecto). Errores: `SERVIDOR_DESCONOCIDO`, `NO_INSTALADO`, `NO_EXISTE`, `DEMASIADOS`.
- `lsp.enviar {lsp_id, mensaje}` → `{}`; escribe `Content-Length` + JSON sin ceder el control antes de escribir (orden garantizado).
- `lsp.detener {lsp_id}` → `{}`.
- Eventos: `lsp.mensaje {lsp_id, mensaje}`, `lsp.terminado {lsp_id, codigo}`.
- [ ] Pruebas que fallan: `test_iniciar_y_eco`, `test_enviar_respeta_el_orden`, `test_no_instalado`, `test_servidor_desconocido`, `test_servidor_que_muere_avisa`, `test_cerrar_conexion_mata_servidores`, `test_trama_rota_se_ignora`.
- [ ] Implementar; commit `feat(puente): canal LSP para servidores de lenguaje`.

### Task 3: App — Python con uv y `.venv` por defecto

**Files:** `ejecucion/DeteccionEjecucion.kt`, `proyectos/Plantillas.kt` (Python → `pyproject.toml`), `proyectos/InicioViewModel.kt` (tras crear Python: proceso `uv sync`), `terminal/SesionesRemotas.kt`/`TerminalesViewModel.kt` (`activar_venv`), `espacio/PantallaEspacio.kt` (menú «Crear entorno de Python»), `lenguajes/Lenguajes.kt`, `termux/GuionesTermux.kt` (paquetes base + `uv`).

**Interfaces (Produces):** `fun conUv(comando: String): String` (antepone la comprobación con el aviso «Falta uv…»); reglas:
- `pyproject.toml` con `[project]` → `uv run <principal>`.
- `requirements.txt` → `uv venv` si falta `.venv`; preparación (solo si falta `.venv`) `uv pip install -r requirements.txt`; ejecuta `.venv/bin/python <principal>`.
- `.py` suelto → `uv venv` si falta `.venv`; `.venv/bin/python <archivo>`.
- [ ] Pruebas que fallan (`DeteccionEjecucionTest`): `test_python_con_pyproject_usa_uv_run`, `test_requirements_crea_venv_e_instala_con_uv`, `test_requirements_con_venv_no_pregunta`, `test_py_suelto_usa_el_venv`, `test_python_sin_uv_explica`; `PlantillasTest`: `test_plantilla_python_es_proyecto_uv`; prueba del puente real: la terminal recibe `activar_venv`.
- [ ] Implementar; commit `feat(app): Python con uv y .venv por defecto`.

### Task 4: App — cliente LSP y AyudaPython

**Files:** create `lsp/ClienteLsp.kt`, `lsp/AyudaPython.kt`, `lsp/UriArchivo.kt`; tests `lsp/UriArchivoTest.kt`, `lsp/AyudaPythonTest.kt` (puente real + servidor LSP falso).

**Interfaces (Produces):**
- `uriDeArchivo(absoluta: String): String`, `rutaDeUri(uri: String): String?`.
- `data class Diagnostico(linea, columna, lineaFin, columnaFin, severidad: Severidad, mensaje, fuente: String?)`; `enum Severidad { ERROR, AVISO, INFO }`.
- `data class Sugerencia(etiqueta, insertar, detalle: String?, tipo: TipoSugerencia, orden: String)`.
- `class AyudaPython(canal, proyecto, alcance)`: `estado: StateFlow<EstadoAyuda>` (`Inactiva`, `Arrancando`, `Lista`, `NoInstalada`, `Fallo(mensaje)`), `diagnosticos: StateFlow<Map<String, List<Diagnostico>>>`, `abrir(ruta, texto)`, `cambiar(ruta, texto)`, `cerrar(ruta)`, `suspend completar(ruta, linea, columna): List<Sugerencia>?`, `refrescarEntorno()`, `suspend detener()`.
- [ ] Pruebas que fallan: `test_uri_ida_y_vuelta`, `test_abre_y_recibe_diagnosticos_de_ambos`, `test_sugerencias_ven_el_ultimo_texto`, `test_responde_configuracion_con_el_venv`, `test_sin_servidores_no_rompe`, `test_reconexion_reabre_los_documentos`.
- [ ] Implementar; commit `feat(app): cliente LSP y ayuda para Python`.

### Task 5: App — Sora, problemas y gestor de lenguajes

**Files:** create `editor/LenguajeConAyuda.kt`, `editor/Diagnosticos.kt`; modify `espacio/EditoresAbiertos.kt`, `espacio/EspacioViewModel.kt`, `espacio/PantallaEspacio.kt` (contador y lista «Problemas»), `lenguajes/*` (tarjeta «Ayuda para Python»); tests `editor/DiagnosticosTest.kt`, `editor/LenguajeConAyudaTest.kt`, `HumoTest`.

**Interfaces (Produces):** `fun regiones(texto: Content, lista: List<Diagnostico>): List<DiagnosticRegion>` (recorta posiciones); `class LenguajeConAyuda(base: Language, pedir: (linea, columna) -> List<Sugerencia>?) : Language`; solo pide a Pyright si hay prefijo o justo detrás de «.».
- [ ] Pruebas que fallan: `test_diagnostico_fuera_de_rango`, `test_severidades`, `test_sugerencias_con_prefijo`, `test_sin_prefijo_ni_punto_no_pregunta`, humo con «Problemas».
- [ ] Implementar; commit `feat(app): sugerencias y errores de Python en el editor`.

### Task 6: Entrega 1.1.0

`versionCode = 7`, `versionName = "1.1.0"`; lista de comprobación nueva (sección 9: sangría, X de la terminal, uv/.venv, ayuda para Python); todas las pruebas, APK, revisión final.
