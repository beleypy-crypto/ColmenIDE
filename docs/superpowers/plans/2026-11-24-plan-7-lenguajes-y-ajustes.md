# Plan 7: lenguajes, ajustes y entrega 1.0

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** El dueño instala y quita cada uno de los cinco lenguajes con un toque,
ajusta el tamaño de letra y el tema, gestiona su cuenta de Git y el puente desde
**Ajustes**, y recibe ColmenIDE 1.0 con una lista de comprobación de toda la app.

**Architecture:** El puente ya tiene `paquetes.catalogo/instalar/quitar` (§6.5).
La app añade `Lenguajes` (tipado), `LenguajesViewModel` que sigue la sesión de
`pkg` (su salida se ve con `VistaTerminal`), un paso opcional en la configuración
guiada, y `Ajustes` (preferencias observables) que alimentan el tema de Compose,
el tema TextMate del editor y el tamaño de letra del editor y la terminal.

**Tech Stack:** el de los planes 4–6. Para la prueba de humo: Robolectric y
`androidx.compose.ui:ui-test-junit4` (solo en pruebas).

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md` (§6.1 gestor
de lenguajes, ajustes y configuración guiada, §6.5 paquetes, §3 espacio).

## Global Constraints

- Todo lo de los planes 3–6 sigue vigente.
- Paquetes por lenguaje (§6.5): Python `python`; JavaScript `nodejs-lts`; Java `openjdk-21`, `maven`, `gradle`; C++ `clang`, `cmake`, `make`; Rust `rust`. Python no se puede quitar (lo usa el puente).
- Espacio aproximado que se muestra antes de instalar: Python 100 MB, JavaScript 80 MB, Java 450 MB, C++ 350 MB, Rust 600 MB («aprox.»). Una vez instalado se muestra el tamaño real que da el puente.
- Ajustes: tamaño de letra del editor de 11 a 24 sp (15 por defecto; la terminal usa 1 menos), tema oscuro, claro o el del sistema; cuenta de Git; estado del puente; lenguajes; repetir la configuración; versión de la app y del puente; licencias de terceros.
- Tema claro con la paleta de la marca: fondo crema `#FFF3D1`, superficie `#FFE7B0`, primario naranja `#E89400`, texto `#22180C`; el editor usa `light-plus`. La terminal mantiene sus colores oscuros.

## Review Focus

1. **Instalar un lenguaje grande sin red o cerrando la app a medias**: la sesión sigue en el puente; al volver se ve su estado y el catálogo se recarga. Prueba `test_operacion_en_curso_se_retoma` (Tarea 2).
2. **Quitar Python**: no se ofrece; si el puente responde `REQUERIDO_POR_PUENTE`, se explica. Prueba `test_python_no_se_quita` (Tarea 2).
3. **Valores raros en las preferencias** (tamaño fuera de rango, tema desconocido tras una actualización): se corrigen al leer. Prueba `test_valores_fuera_de_rango` (Tarea 1).
4. **Usuario que ya terminó la configuración al actualizar**: el paso nuevo de lenguajes aparece una vez y se puede saltar. Prueba `test_paso_de_lenguajes_se_puede_saltar` (Tarea 2).
5. **Pantallas principales con datos reales**: se dibujan sin cerrarse la app. Prueba de humo (Tarea 4).

---

### Task 1: Ajustes y tema claro

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/Ajustes.kt`
- Modify: `app/src/main/java/dev/colmenide/app/ui/Tema.kt` (esquema claro; `Tema(oscuro: Boolean, …)`), `MainActivity.kt`, `editor/RegistroTextMate.kt` (cambio de tema al vuelo), `Aplicacion.kt`
- Test: `app/src/test/java/dev/colmenide/app/AjustesTest.kt`

**Interfaces:**
- Produces: `enum class ModoTema { OSCURO, CLARO, SISTEMA }`; `class Ajustes(almacen: Almacen)` con `val tamanoLetra: StateFlow<Float>`, `val tema: StateFlow<ModoTema>`, `fun cambiarTamano(sp: Float)` (se limita a 11–24 y se redondea a 0,5), `fun cambiarTema(t: ModoTema)`; `Aplicacion.ajustes`.

- [ ] **Step 1: Pruebas que fallan**: `test_valores_por_defecto` (15 sp, `OSCURO`), `test_se_guardan_y_se_leen` (otra instancia sobre el mismo `Almacen` ve los cambios), `test_valores_fuera_de_rango` (`cambiarTamano(40f)` → 24; almacén con `"abc"` → 15; tema `"MORADO"` → `OSCURO`).
- [ ] **Step 2: Ejecutarlas y ver que fallan**
- [ ] **Step 3: Implementar** (`MainActivity` aplica el tema; `PantallaEspacio` y la terminal reciben el tamaño)
- [ ] **Step 4: Ejecutar y ver que pasan**
- [ ] **Step 5: Commit** — `feat(app): ajustes de letra y tema claro`

### Task 2: Gestor de lenguajes

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/lenguajes/Lenguajes.kt`, `LenguajesViewModel.kt`, `PantallaLenguajes.kt`
- Modify: `configuracion/PasosConfiguracion.kt` (`Paso.LENGUAJES` tras `PUENTE`), `configuracion/PantallaConfiguracion.kt`, `Navegacion.kt` (`Pantalla.Lenguajes`), `MainActivity.kt`
- Test: `app/src/test/java/dev/colmenide/app/lenguajes/LenguajesTest.kt`, `LenguajesViewModelTest.kt`; `configuracion/PasosConfiguracionTest.kt`

**Interfaces:**
- Produces:
  - `data class Lenguaje(val id: String, val nombre: String, val paquetes: List<String>, val instalado: Boolean, val version: String?, val tamanoKib: Long, val aproximadoMb: Int)` con `val quitable: Boolean` (todo menos `python`).
  - `class Lenguajes(canal: CanalPuente)`: `catalogo(): List<Lenguaje>` (en el orden Python, JavaScript, Java, C++, Rust), `instalar(id): String`, `quitar(id): String` (ids de sesión).
  - `class LenguajesViewModel(canal: CanalPuente)`: `val ui: StateFlow<UiLenguajes>` (`lenguajes`, `cargado`, `enCurso: Operacion?` con `id`, `lenguaje`, `instalando`, `sesion`; `aviso`), `recargar()`, `instalar(id)`, `quitar(id)`; al terminar la sesión recarga y avisa («Rust instalado.» / «No se pudo instalar Rust (código N). Mira la salida.»). Si al crearse hay una sesión de `pkg` viva (lanzada antes), la retoma.
- [ ] **Step 1: Pruebas que fallan** (con un `pkg` falso: el puente de prueba se arranca con `comando_pkg` y `comando_dpkg_query` apuntando a guiones de bash en el HOME temporal que simulan instalar y consultar)
  `LenguajesTest`: `test_catalogo_en_orden_y_con_aproximados`, `test_python_no_se_quita` (`quitar("python")` → `ErrorPuente("REQUERIDO_POR_PUENTE")` y `quitable == false`).
  `LenguajesViewModelTest`: `test_instalar_sigue_la_sesion_y_recarga`, `test_operacion_en_curso_se_retoma`.
  `PasosConfiguracionTest`: `test_paso_de_lenguajes_se_puede_saltar` (con los 8 pasos anteriores hechos, el siguiente es `LENGUAJES`; al marcarlo, `LISTO`).
- [ ] **Step 2: Ejecutarlas y ver que fallan**
- [ ] **Step 3: Implementar**: tarjetas por lenguaje (nombre, estado y versión, espacio, paquetes; Instalar o Quitar con confirmación que dice el espacio), salida de `pkg` en una `VistaTerminal` mientras dura. Paso de configuración «Elige tus lenguajes» con la misma lista y «Terminar» (o «Saltar por ahora»).
- [ ] **Step 4: Ejecutar y ver que pasan**
- [ ] **Step 5: Commit** — `feat(app): gestor de lenguajes`

### Task 3: Pantalla Ajustes

**Files:**
- Create: `app/src/main/java/dev/colmenide/app/ajustes/PantallaAjustes.kt`, `app/src/main/java/dev/colmenide/app/ajustes/Licencias.kt`
- Modify: `Navegacion.kt` (`Pantalla.Ajustes`), `MainActivity.kt`, `proyectos/PantallaInicio.kt` (engranaje junto al estado del puente)
- Test: `app/src/test/java/dev/colmenide/app/ajustes/LicenciasTest.kt`

**Interfaces:**
- Produces: `data class Licencia(val nombre: String, val licencia: String, val web: String)`; `val LICENCIAS: List<Licencia>` (Sora Editor LGPL-2.1; terminal-emulator y terminal-view de Termux Apache-2.0; Material Symbols Apache-2.0; tm-grammars y tm-themes MIT; OkHttp Apache-2.0; kotlinx Apache-2.0; Jetpack Compose y AndroidX Apache-2.0).
- [ ] **Step 1: Prueba que falla**: `test_ninguna_licencia_gpl` (ninguna empieza por «GPL»; están Sora y Termux).
- [ ] **Step 2: Ejecutarla y ver que falla**
- [ ] **Step 3: Implementar**: secciones Editor (deslizador de letra con muestra), Tema (tres opciones), Cuenta de Git (`DialogoCredenciales`), Lenguajes (→ gestor), Puente (estado y → pantalla Puente), Configuración (repetir), Acerca de (versión de la app y del puente, licencias).
- [ ] **Step 4: Ejecutar y ver que pasa**
- [ ] **Step 5: Commit** — `feat(app): pantalla de ajustes`

### Task 4: Prueba de humo de las pantallas

**Files:**
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts` (Robolectric y Compose UI test solo en `testImplementation`; `unitTests.isIncludeAndroidResources = true`)
- Test: `app/src/test/java/dev/colmenide/app/HumoTest.kt`

- [ ] **Step 1: Prueba**: con un `CanalPuente` falso que contesta `archivos.*`, `git.*`, `sesiones.*` y `paquetes.catalogo` en memoria, se dibujan sin excepción `PantallaInicio` (con proyectos), `PantallaEspacio` (con un archivo `.py` abierto en Sora y el panel de terminal a media pantalla), `PantallaGit` (con cambios), `PantallaLenguajes` y `PantallaAjustes`, en tema oscuro y claro. Se comprueba un texto visible de cada una.
- [ ] **Step 2: Ejecutarla**; si algo se cierra, se arregla con su prueba.
- [ ] **Step 3: Commit** — `test(app): prueba de humo de las pantallas`

### Task 5: Entrega 1.0.0

**Files:**
- Modify: `app/build.gradle.kts` (`versionCode = 6`, `versionName = "1.0.0"`), `docs/superpowers/plans/2026-11-24-hoja-de-ruta.md`
- Create: `docs/pruebas/2026-11-24-prueba-de-colmenide-1.0.md` (lista de comprobación de toda la app: instalar encima, configuración y paso de lenguajes, proyectos y plantillas, explorador, editor y teclado, guardado y borradores, terminal, ▶ Ejecutar por lenguaje, vista previa React/Vite y Express, Git con un repositorio de GitHub, lenguajes, ajustes, resistencia)

- [ ] **Step 1: Ejecutar todas las pruebas y compilar el APK** — Expected: BUILD SUCCESSFUL; `versionCode='6' versionName='1.0.0'`
- [ ] **Step 2: Commit** — `docs: ColmenIDE 1.0 y lista de comprobación`
