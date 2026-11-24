# Plan 1: Prueba de editores — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Construir una APK de prueba con los tres editores candidatos (Sora,
CodeMirror 6 y Monaco) para que el dueño los compare en su Samsung Galaxy con
Android 14 y se elija el editor de la app.

**Architecture:** Proyecto Gradle en la raíz del repositorio con un módulo
`:prueba-editores` (app Android desechable). Una pantalla de inicio en Compose
lleva a tres pantallas de editor: Sora es una vista nativa dentro de
`AndroidView`, y CodeMirror y Monaco son páginas web compiladas con Vite,
empaquetadas en `assets/web/` y servidas con `WebViewAssetLoader`. Las tres
comparten la misma barra de teclas y las mismas muestras de código. Esta APK
es una prueba: no lleva lógica de producto y se borra cuando el plan 3 tenga
la app real. La configuración de Gradle y el script del SDK sí se conservan.

**Tech Stack:** Kotlin 2.4.21, Android Gradle Plugin 9.5.2, Gradle 9.9.2,
Jetpack Compose (BOM 2026.11.01), `androidx.activity:activity-compose:1.13.0`,
`androidx.webkit:webkit:1.18.0`, Sora Editor 0.24.7 (`io.github.rosemoe:editor-bom`,
`editor`, `language-textmate`), gramáticas y temas TextMate de npm
(`tm-grammars@1.32.22`, `tm-themes@1.12.12`), CodeMirror 6 (`codemirror@6.0.2`,
`@codemirror/lang-python@6.2.1`, `lang-javascript@6.2.5`, `lang-java@6.0.2`,
`lang-cpp@6.0.3`, `lang-rust@6.0.2`, `@codemirror/theme-one-dark@6.1.3`),
`monaco-editor@0.58.0`, `vite@8.3.8`, JUnit 4 para pruebas unitarias.

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md` (§6.2
es la que este plan ejecuta).

## Global Constraints

- minSdk 26 (Android 8). compileSdk y targetSdk 36.
- Kotlin + Jetpack Compose. Interfaz en **español**.
- Pensada para **teléfono en vertical**; debe seguir funcionando al girar.
- **Funciona sin internet**: todo (gramáticas, temas, páginas web, editores)
  va dentro del APK. Ninguna petición de red en tiempo de ejecución.
- Paquete Android: `dev.miapp.pruebaeditores`; nombre visible: "Prueba de editores".
  (El nombre definitivo de la app se decide en el plan 3).
- Orden de preferencia previo de los editores: 1. Sora, 2. CodeMirror 6, 3. Monaco.
- Teclados de la prueba: **Teclado Samsung** y **Gboard**.
- Sin dependencias con licencia GPL (TermuC solo es referencia, no se copia código).

## Review Focus

1. **Composición del Teclado Samsung** (predicción, autocorrección, letras con
   tilde, borrar mantenido): no debe duplicar ni perder letras. Lo prueba el
   dueño con la lista de la Tarea 5; el plan lo convierte en los puntos 1–4 de
   esa lista.
2. **Girar el teléfono** no debe perder el texto ni la posición del cursor.
   Cada pantalla de editor guarda su texto con `rememberSaveable` (Tareas 2 y 3)
   y la lista lo comprueba (punto 8).
3. **Archivo grande** (5 000 líneas): abrir, desplazarse y escribir al final
   sin retraso apreciable. `generarArchivoGrande` tiene prueba unitaria
   (Tarea 1) y la lista lo comprueba (punto 6).
4. **Sin internet**: el teléfono en modo avión debe cargar los tres editores
   con colores. La Tarea 3 verifica que no hay URLs `http(s)://` externas en
   `assets/web/`, y la lista lo comprueba (punto 10).
5. **Texto con comillas, barras y saltos de línea** al pasar de Kotlin a
   JavaScript (barra de teclas, cargar muestra): no debe romper el editor web.
   `comoLiteralJs` tiene prueba unitaria (Tarea 3).

---

### Task 1: SDK de Android, proyecto Gradle y pantalla de inicio de la prueba

**Files:**
- Create: `scripts/instalar-sdk-android.sh`
- Create: `.gitignore`
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`
- Create: `gradle/wrapper/*`, `gradlew`, `gradlew.bat` (generados con `gradle wrapper`)
- Create: `prueba-editores/build.gradle.kts`
- Create: `prueba-editores/src/main/AndroidManifest.xml`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/MainActivity.kt`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/Tecla.kt`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/BarraTeclas.kt`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/MuestrasCodigo.kt`
- Test: `prueba-editores/src/test/java/dev/miapp/pruebaeditores/MuestrasCodigoTest.kt`

**Interfaces:**
- Produces:
  - `enum class Lenguaje(val id: String, val extension: String) { PYTHON("python","py"), JAVASCRIPT("javascript","js"), JAVA("java","java"), CPP("cpp","cpp"), RUST("rust","rs") }`
  - `sealed interface Tecla { data class Texto(val texto: String) : Tecla; data object Tab : Tecla; data object Izquierda : Tecla; data object Derecha : Tecla; data object Arriba : Tecla; data object Abajo : Tecla; data object Deshacer : Tecla }`
  - `@Composable fun BarraTeclas(alPulsar: (Tecla) -> Unit, modifier: Modifier = Modifier)` — fila desplazable horizontalmente con: Tab, ←, →, ↑, ↓, `{`, `}`, `[`, `]`, `(`, `)`, `<`, `>`, `;`, `:`, `"`, `'`, `=`, `/`, `\`, `|`, `_`, `-`, Deshacer. Botones de al menos 48 dp de alto.
  - `object MuestrasCodigo { fun muestra(lenguaje: Lenguaje): String; fun generarArchivoGrande(lenguaje: Lenguaje, lineas: Int): String }`
  - Rutas de navegación en `MainActivity`: `"inicio"`, `"sora/{lenguaje}/{grande}"`, `"web/{editor}/{lenguaje}/{grande}"` donde `editor` es `"codemirror"` o `"monaco"`. Las Tareas 2–4 registran sus pantallas en esas rutas.

- [ ] **Step 1: Escribir `scripts/instalar-sdk-android.sh`**

Idempotente (`set -euo pipefail`; si ya existe `$ANDROID_HOME/platforms/android-36`, no hace nada).
`ANDROID_HOME` por defecto `$HOME/android-sdk`. Descarga
`https://dl.google.com/android/repository/commandlinetools-linux-16111833_latest.zip`,
lo descomprime en `$ANDROID_HOME/cmdline-tools/latest/`, acepta licencias
(`yes | sdkmanager --licenses`) e instala `platform-tools`,
`platforms;android-36`, `build-tools;36.1.0`. Al final escribe
`sdk.dir=$ANDROID_HOME` en `local.properties` en la raíz del repositorio.

- [ ] **Step 2: Ejecutarlo**

Run: `bash scripts/instalar-sdk-android.sh && ls $HOME/android-sdk/platforms`
Expected: `android-36`

- [ ] **Step 3: Crear el proyecto Gradle**

`gradle/libs.versions.toml` con las versiones del Tech Stack. Raíz:
plugins `com.android.application` y `org.jetbrains.kotlin.plugin.compose`
con `apply false` (AGP 9 trae Kotlin integrado; si el build pide el plugin
`org.jetbrains.kotlin.android`, añadirlo con la misma versión de Kotlin).
`settings.gradle.kts`: repositorios `google()` y `mavenCentral()`,
`include(":prueba-editores")`. `.gitignore`: `.gradle/`, `build/`,
`local.properties`, `*.apk`, `node_modules/`, `prueba-editores/src/main/assets/web/`,
`prueba-editores/src/main/assets/textmate/` (los assets se generan; ver Tareas 2 y 3).
Generar el wrapper con `/opt/gradle/bin/gradle wrapper --gradle-version 9.9.2`.

- [ ] **Step 4: Escribir la prueba que falla**

```kotlin
class MuestrasCodigoTest {
    @Test fun hayMuestraParaCadaLenguaje() {
        Lenguaje.entries.forEach { assertTrue(MuestrasCodigo.muestra(it).lines().size >= 15) }
    }
    @Test fun archivoGrandeTieneLasLineasPedidas() {
        Lenguaje.entries.forEach { assertEquals(5000, MuestrasCodigo.generarArchivoGrande(it, 5000).lines().size) }
    }
    @Test fun muestraDePythonTieneTildesYEmoji() {
        val m = MuestrasCodigo.muestra(Lenguaje.PYTHON)
        assertTrue(m.contains("ñ") && m.contains("á") && m.contains("😀"))
    }
}
```

- [ ] **Step 5: Ejecutarla y ver que falla**

Run: `./gradlew :prueba-editores:testDebugUnitTest`
Expected: FAIL (no compila: `Lenguaje` y `MuestrasCodigo` no existen)

- [ ] **Step 6: Implementar `Lenguaje`, `MuestrasCodigo`, `Tecla`, `BarraTeclas` y `MainActivity`**

Muestras: un programa corto y realista por lenguaje (función, bucle, clase o
struct, cadena con tildes `"Ñandú, canción"` y un emoji en un comentario).
`generarArchivoGrande` repite la muestra hasta llegar exactamente a `lineas`
líneas. `MainActivity` (tema oscuro Material 3, `enableEdgeToEdge`,
`windowSoftInputMode="adjustResize"` en el manifest) muestra en `"inicio"`:
selector de lenguaje, interruptor "Archivo grande (5 000 líneas)" y tres
botones grandes: "Sora (nativo)", "CodeMirror 6", "Monaco (VS Code)". Mientras
las Tareas 2–4 no existan, las rutas muestran un texto "Pendiente".

- [ ] **Step 7: Ejecutar pruebas y construir**

Run: `./gradlew :prueba-editores:testDebugUnitTest :prueba-editores:assembleDebug`
Expected: `BUILD SUCCESSFUL`; existe `prueba-editores/build/outputs/apk/debug/prueba-editores-debug.apk`

- [ ] **Step 8: Commit**

```bash
git add .gitignore settings.gradle.kts build.gradle.kts gradle.properties gradle gradlew gradlew.bat scripts/instalar-sdk-android.sh prueba-editores
git commit -m "feat(prueba-editores): proyecto Gradle, SDK y pantalla de inicio"
```

---

### Task 2: Pantalla del editor Sora (nativo)

**Files:**
- Create: `prueba-editores/assets-fuente/textmate/languages.json`
- Create: `prueba-editores/assets-fuente/textmate/<lenguaje>/language-configuration.json` (python, javascript, java, cpp, rust)
- Create: `scripts/copiar-gramaticas.sh`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/sora/PantallaSora.kt`
- Modify: `prueba-editores/build.gradle.kts` (dependencias Sora; tarea que ejecuta `copiar-gramaticas.sh` antes de `preBuild`)
- Modify: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/MainActivity.kt` (ruta `sora/...`)

**Interfaces:**
- Consumes: `Lenguaje`, `Tecla`, `BarraTeclas`, `MuestrasCodigo` (Tarea 1).
- Produces: `@Composable fun PantallaSora(lenguaje: Lenguaje, grande: Boolean)`.

- [ ] **Step 1: Escribir `scripts/copiar-gramaticas.sh`**

Hace `npm pack tm-grammars@1.32.22 tm-themes@1.12.12` en un directorio
temporal y copia a `prueba-editores/src/main/assets/textmate/`:
`grammars/{python,javascript,java,cpp,c,rust}.json` (c porque cpp lo incluye)
y `themes/dark-plus.json`; después copia `assets-fuente/textmate/` encima.
Idempotente.

- [ ] **Step 2: `languages.json` y las configuraciones de lenguaje**

`languages.json` en el formato de Sora (`{"languages":[{"grammar":…,"name":…,"scopeName":…,"languageConfiguration":…}]}`)
con scopeName `source.python`, `source.js`, `source.java`, `source.cpp`,
`source.c`, `source.rust`. Cada `language-configuration.json` define
`brackets`, `autoClosingPairs` (`{}`, `[]`, `()`, `""`, `''`) y `onEnterRules`
o `indentationRules` para que Enter después de `:` (Python) o de `{` (resto)
añada un nivel de sangría.

- [ ] **Step 3: Implementar `PantallaSora`**

`CodeEditor` dentro de `AndroidView`. Registro una sola vez por proceso:
`FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(assets))`,
`GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")`,
tema `dark-plus` con `ThemeRegistry`. Lenguaje con
`TextMateLanguage.create(<scopeName>, true)`. Texto inicial =
`MuestrasCodigo.muestra(lenguaje)` o `generarArchivoGrande(lenguaje, 5000)`.
Texto guardado con `rememberSaveable` para sobrevivir al giro. Debajo,
`BarraTeclas`: `Texto` → `editor.insertText(texto, texto.length)`; `Tab` →
`editor.indentOrCommitTab()`; flechas → `editor.moveSelection(SelectionMovement.LEFT/RIGHT/UP/DOWN)`;
`Deshacer` → `editor.undo()`. Si algún método tiene otro nombre en 0.24.7, usar
el equivalente de esa versión.

- [ ] **Step 4: Construir y verificar assets**

Run: `./gradlew :prueba-editores:assembleDebug && unzip -l prueba-editores/build/outputs/apk/debug/prueba-editores-debug.apk | grep -c 'assets/textmate/'`
Expected: `BUILD SUCCESSFUL` y un número ≥ 13 (6 gramáticas + tema + languages.json + 5 configuraciones)

- [ ] **Step 5: Commit**

```bash
git add scripts/copiar-gramaticas.sh prueba-editores
git commit -m "feat(prueba-editores): editor Sora con gramáticas TextMate"
```

---

### Task 3: Proyecto web y pantalla de CodeMirror 6

**Files:**
- Create: `prueba-editores/web/package.json`, `prueba-editores/web/package-lock.json`, `prueba-editores/web/vite.config.js`
- Create: `prueba-editores/web/codemirror.html`, `prueba-editores/web/src/codemirror.js`
- Create: `prueba-editores/web/src/puente-editor.js` (API común `window.editor`)
- Create: `prueba-editores/web/verificar-sin-red.mjs`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/web/PantallaWeb.kt`
- Create: `prueba-editores/src/main/java/dev/miapp/pruebaeditores/web/LiteralJs.kt`
- Test: `prueba-editores/src/test/java/dev/miapp/pruebaeditores/web/LiteralJsTest.kt`
- Modify: `prueba-editores/build.gradle.kts` (tarea `npm ci && npm run build` en `web/` antes de `preBuild`; dependencia `androidx.webkit`)
- Modify: `MainActivity.kt` (ruta `web/...`)

**Interfaces:**
- Consumes: `Lenguaje`, `Tecla`, `BarraTeclas`, `MuestrasCodigo` (Tarea 1).
- Produces:
  - `fun comoLiteralJs(texto: String): String`: devuelve un literal de cadena JavaScript con comillas dobles, válido para `evaluateJavascript`.
  - `@Composable fun PantallaWeb(editor: String, lenguaje: Lenguaje, grande: Boolean)`: carga `https://appassets.androidplatform.net/assets/web/<editor>.html`.
  - API JavaScript que implementa cada página (Monaco la reutiliza en la Tarea 4): `window.editor = { cargar(texto, lenguajeId), insertar(texto), tab(), mover(direccion /* "izquierda"|"derecha"|"arriba"|"abajo" */), deshacer(), texto() }`.
  - Vite multipágina: `build.outDir = "../src/main/assets/web"`, `base: "./"`, entradas `codemirror.html` (y `monaco.html` en la Tarea 4).

- [ ] **Step 1: Escribir la prueba que falla**

```kotlin
class LiteralJsTest {
    @Test fun escapaComillasBarrasYSaltos() {
        assertEquals("\"a\\\"b\\\\c\\nd\"", comoLiteralJs("a\"b\\c\nd"))
    }
    @Test fun escapaSeparadoresDeLineaUnicode() {
        assertEquals("\"\\u2028\\u2029\"", comoLiteralJs("  "))
    }
    @Test fun conservaTildesYEmoji() {
        assertEquals("\"ñá😀\"", comoLiteralJs("ñá😀"))
    }
}
```

- [ ] **Step 2: Ejecutarla y ver que falla**

Run: `./gradlew :prueba-editores:testDebugUnitTest --tests '*LiteralJsTest*'`
Expected: FAIL (`comoLiteralJs` no existe)

- [ ] **Step 3: Implementar `comoLiteralJs`**

Escapa `\`, `"`, `\n`, `\r`, `\t`, U+2028, U+2029 y caracteres de control < 0x20 (como `\uXXXX`).

- [ ] **Step 4: Ejecutar y ver que pasa**

Run: `./gradlew :prueba-editores:testDebugUnitTest --tests '*LiteralJsTest*'`
Expected: PASS

- [ ] **Step 5: Página de CodeMirror y `PantallaWeb`**

`codemirror.js`: `EditorView` con `basicSetup`, `oneDark`, lenguaje según
`lenguajeId` (`python()`, `javascript()`, `java()`, `cpp()`, `rust()`),
`indentUnit` de 4 espacios. Implementa `window.editor` y avisa a Android con
`Android.listo()` al cargar. `PantallaWeb`: `WebView` dentro de `AndroidView`
con `javaScriptEnabled`, `WebViewAssetLoader` (`AssetsPathHandler` en
`/assets/`), sin acceso a archivos ni a contenido de red
(`blockNetworkLoads = true`). Interfaz JavaScript `Android` con `listo()`, que
al recibirse llama a `editor.cargar(<comoLiteralJs(texto)>, "<lenguaje.id>")`.
`BarraTeclas` → `evaluateJavascript("editor.insertar(…)")` y similares. Al
girar, guarda `editor.texto()` en `rememberSaveable` y lo vuelve a cargar.

- [ ] **Step 6: `verificar-sin-red.mjs`**

Recorre `src/main/assets/web/` y falla (código 1) si algún `.html`, `.js` o
`.css` contiene `http://` o `https://` salvo `appassets.androidplatform.net`,
`www.w3.org` (espacios de nombres SVG/XML) y textos de licencia en
comentarios. `npm run build` lo ejecuta al terminar `vite build`.

- [ ] **Step 7: Construir y verificar**

Run: `./gradlew :prueba-editores:testDebugUnitTest :prueba-editores:assembleDebug && unzip -l prueba-editores/build/outputs/apk/debug/prueba-editores-debug.apk | grep 'assets/web/codemirror.html'`
Expected: `BUILD SUCCESSFUL` y la línea de `assets/web/codemirror.html`

- [ ] **Step 8: Commit**

```bash
git add prueba-editores
git commit -m "feat(prueba-editores): editor CodeMirror 6 en WebView"
```

---

### Task 4: Pantalla de Monaco

**Files:**
- Create: `prueba-editores/web/monaco.html`, `prueba-editores/web/src/monaco.js`
- Modify: `prueba-editores/web/vite.config.js` (entrada `monaco.html`)
- Modify: `prueba-editores/web/package.json` (dependencia `monaco-editor@0.58.0`)

**Interfaces:**
- Consumes: API `window.editor` y `Android.listo()` (Tarea 3); `PantallaWeb` con `editor = "monaco"`.
- Produces: `assets/web/monaco.html`.

- [ ] **Step 1: Implementar `monaco.js`**

`monaco.editor.create` con tema `vs-dark`, `automaticLayout: true`,
`minimap: { enabled: false }`, `fontSize: 15`, `wordWrap: "off"`. Lenguajes:
`python`, `javascript`, `java`, `cpp`, `rust` (los resaltados básicos de
Monaco, sin servicios de lenguaje). Solo el worker de edición:
`self.MonacoEnvironment = { getWorker: () => new EditorWorker() }` con
`import EditorWorker from "monaco-editor/esm/vs/editor/editor.worker?worker"`.
Implementa la misma API `window.editor` y llama a `Android.listo()`.

- [ ] **Step 2: Construir y verificar**

Run: `./gradlew :prueba-editores:assembleDebug && unzip -l prueba-editores/build/outputs/apk/debug/prueba-editores-debug.apk | grep 'assets/web/monaco.html'`
Expected: `BUILD SUCCESSFUL`, la línea de `assets/web/monaco.html` y `verificar-sin-red.mjs` sin errores

- [ ] **Step 3: Commit**

```bash
git add prueba-editores
git commit -m "feat(prueba-editores): editor Monaco en WebView"
```

---

### Task 5: Lista de comprobación, entrega de la APK y decisión

**Files:**
- Create: `docs/pruebas/2026-11-24-prueba-de-editores.md`
- Modify (al final, con los resultados): `docs/superpowers/specs/2026-11-24-editor-android-design.md` §6.2

**Interfaces:**
- Consumes: la APK de las Tareas 1–4.
- Produces: el editor elegido, registrado en §6.2 del diseño. El plan 3 lo usa.

- [ ] **Step 1: Escribir la lista de comprobación**

En español sencillo. Empieza con cómo instalar la APK en el Galaxy (abrir el
archivo desde "Mis archivos" y permitir "Instalar aplicaciones desconocidas"
para esa app). Luego una tabla con una fila por punto y columnas
`Sora · Samsung | Sora · Gboard | CodeMirror · Samsung | CodeMirror · Gboard | Monaco · Samsung | Monaco · Gboard`,
para marcar ✅/❌. Puntos (lenguaje Python salvo que se indique):

1. Escribir `def suma(a, b):` y Enter → la línea nueva queda con sangría; ninguna letra duplicada ni perdida.
2. Escribir `canción ñandú` → las tildes y la ñ salen bien a la primera.
3. Tocar una sugerencia de la barra de predicción del teclado → reemplaza la palabra correcta, sin duplicar.
4. Mantener pulsado borrar 3 segundos → borra seguido, sin saltos ni bloqueos.
5. Doble toque en una palabra y arrastrar las asas → selecciona lo esperado; copiar y pegar 20 líneas funciona.
6. Activar "Archivo grande", abrir, desplazarse hasta el final y escribir → sin retraso apreciable.
7. Barra de teclas: Tab, ←, →, `{` y Deshacer hacen lo que dicen.
8. Girar el teléfono con texto escrito → no se pierde el texto.
9. JavaScript: escribir `function f() {` y Enter → sangría y `}` correcta.
10. En modo avión, abrir cada editor → carga con colores.

Al final: una nota de comodidad de 1 a 5 por editor y un espacio para
comentarios. **Regla de decisión:** gana el primero en el orden de preferencia
(Sora, CodeMirror, Monaco) que pase los 10 puntos con los dos teclados; si
ninguno los pasa todos, gana el que pase más con el Teclado Samsung, y si hay
empate, el de mayor comodidad.

- [ ] **Step 2: Construir la APK final y enviarla al dueño**

Run: `./gradlew :prueba-editores:assembleDebug`
Expected: `BUILD SUCCESSFUL`. Enviar
`prueba-editores/build/outputs/apk/debug/prueba-editores-debug.apk` y la lista
de comprobación al dueño (con la herramienta de enviar archivos de la sesión).
La APK **no** se añade a Git.

- [ ] **Step 3: Commit de la lista**

```bash
git add docs/pruebas/2026-11-24-prueba-de-editores.md
git commit -m "docs: lista de comprobación de la prueba de editores"
```

- [ ] **Step 4: Registrar resultados y decisión (cuando el dueño responda)**

Copiar los resultados del dueño en la tabla, aplicar la regla de decisión y
actualizar §6.2 del diseño con el editor elegido y el porqué. Si gana un
editor web, anotar también qué comportamiento falló en Sora.

```bash
git add docs/pruebas/2026-11-24-prueba-de-editores.md docs/superpowers/specs/2026-11-24-editor-android-design.md
git commit -m "docs: resultado de la prueba de editores"
```
