# Diseño: entorno de programación para Android apoyado en Termux

Fecha: 2026-11-24 · Estado: borrador para revisión · Nombre de la app: por definir

## 1. Intención

El dueño del proyecto quiere **programar proyectos completos desde su teléfono
Android** e **instalar paquetes**, con una experiencia inspirada en VS Code
pero **adaptada a pantalla táctil**, no VS Code de escritorio comprimido en un
teléfono.

Lenguajes que deben funcionar "completamente" (escribir, instalar paquetes,
compilar, ejecutar): **Python, JavaScript, Java, C++ y Rust**. Usos: webs y
scripts.

Uso: **personal**. Se instala como `.apk` (sideload). **No** se publica en
Play Store.

## 2. Objetivos, no-objetivos y anti-objetivos

**Objetivos (versión 1)**

- Crear, abrir y organizar proyectos (carpetas) en el teléfono.
- Editar código con resaltado por lenguaje, autocompletado básico,
  buscar/reemplazar y deshacer/rehacer, con pestañas y explorador de archivos.
- Barra de teclas extra sobre el teclado del teléfono.
- Botón **▶ Ejecutar** que sabe compilar/ejecutar según el lenguaje y el tipo
  de proyecto.
- **Terminal real e interactiva** dentro de la app (programas que piden datos,
  servidores con salida en vivo, `Ctrl+C`).
- Instalar paquetes con `pip`, `npm`, `cargo`, Maven/Gradle y herramientas de
  C++ (desde la terminal y desde el flujo de ejecución).
- **Gestor de lenguajes**: instalar/quitar cada uno de los cinco lenguajes con
  un toque.
- **Vista previa web**: ver dentro de la app una web servida desde el
  proyecto (`localhost`).
- **Git**: clonar, ver cambios, ver diferencias, hacer commit, push/pull y
  cambiar/crear ramas, desde un panel táctil.
- **Primera configuración guiada**: detectar Termux, guiar el permiso de
  comandos externos, instalar el puente y los lenguajes elegidos.

**Para versiones posteriores (no en v1)**

- Autocompletado inteligente y errores en vivo (servidores de lenguaje / LSP).
  *El puente de v1 debe diseñarse para poder transportar LSP sin rehacerlo
  (ver §6.3).*
- Depurador, extensiones, temas personalizables.

**No-objetivos**

- Publicar en Play Store.
- Compilar apps Android (APK) desde el teléfono.
- Ejecución en la nube o servidores remotos.
- Compatibilidad con extensiones de VS Code.

**Anti-objetivos (sería un fracaso aunque "funcione")**

- Una interfaz de escritorio diminuta que obliga a hacer zoom o a apuntar con
  precisión.
- Escribir en el editor es incómodo o falla con el teclado táctil (Gboard,
  SwiftKey): letras duplicadas, cursor que salta, autocorrección que rompe el
  código.
- Que la terminal no sea interactiva o pierda la salida.
- Que se pierda trabajo (archivos sin guardar al cerrar o al matar Android el
  proceso).

## 3. Restricciones

- **Termux es el Linux.** Debe instalarse desde **F-Droid o GitHub** (la
  versión de Play Store es limitada). La app no incluye su propio Linux.
- Termux debe tener `allow-external-apps = true` en
  `~/.termux/termux.properties`, y la app pide el permiso Android
  `com.termux.permission.RUN_COMMAND`.
- **Los proyectos viven dentro de Termux** (`~/proyectos/` en el home de
  Termux), no en el almacenamiento compartido (`/sdcard`). Motivo: el
  almacenamiento compartido no permite ejecutar binarios ni crear enlaces
  simbólicos, lo que rompe `npm install` (`node_modules/.bin`), los
  ejecutables de `cargo`/`clang++` y los entornos virtuales de Python. Como la
  app no puede leer el home de Termux directamente, **todo acceso a archivos
  pasa por el puente**.
- Espacio: con los cinco lenguajes ~2–3 GB (Rust y Java son lo más pesado). De
  ahí el gestor "instala solo lo que uses".
- Rendimiento: compilar Rust, C++ y Java grande es lento en un teléfono; la UI
  debe mostrar progreso y no bloquearse.
- Android puede matar procesos en segundo plano; el puente debe poder
  arrancarse de nuevo automáticamente y la app debe reconectar.
- Procesadores: ARM64 (aarch64) como objetivo principal.

## 4. Enfoques considerados

| Enfoque | Qué es | Ventajas | Desventajas |
|---|---|---|---|
| A. Envolver code-server | code-server corre en Termux; la app lo muestra a pantalla completa con barra de teclas | VS Code real casi inmediato: extensiones, Git, terminal | Interfaz de escritorio en el teléfono; adaptar la UI es casi imposible porque no es código propio |
| **B. App propia + editor web + puente en Termux (elegido)** | App Android nativa con diseño táctil; editor de código web dentro; un puente en Termux da archivos, terminal, procesos y Git | Diseñada para el dedo; código propio que se puede mejorar; base lista para LSP | Más trabajo |
| C. App propia con comandos sueltos a Termux (`RUN_COMMAND`) | Igual que B pero sin puente | Más simple | Terminal no interactiva, sin salida en vivo; no sirve para servidores ni scripts que piden datos |

**Elegido: B**, por decisión del dueño, porque es el único enfoque diseñado
para uso táctil desde el principio y que sigue siendo propio para crecer.
A queda como posible prueba rápida opcional para "sentir" VS Code en el
teléfono; no forma parte del producto.

## 5. Arquitectura

```
┌───────────────────── App Android (Kotlin) ─────────────────────┐
│  Interfaz nativa (Jetpack Compose): explorador, pestañas,      │
│  barra de teclas, panel Git, gestor de lenguajes, ajustes      │
│        │                                                       │
│        ├── WebView: editor de código (Monaco o CodeMirror 6)   │
│        ├── Terminal (emulador de terminal)                     │
│        └── WebView: vista previa web → http://127.0.0.1:PUERTO │
│                         │                                      │
│        Cliente del puente (WebSocket a 127.0.0.1 + token)      │
└─────────────────────────┼──────────────────────────────────────┘
                          │ localhost
┌─────────────────────────┼──────────── Termux ──────────────────┐
│  Puente: servidor local │                                      │
│   • archivos (leer, escribir, listar, vigilar cambios)         │
│   • terminales (PTY) y procesos                                │
│   • git (CLI de git)                                           │
│   • gestión de paquetes de lenguajes (pkg)                     │
│   • [futuro] canal LSP hacia servidores de lenguaje            │
│  ~/proyectos/…   python · node · openjdk · clang · rust · git  │
└────────────────────────────────────────────────────────────────┘
```

Arranque: la app usa el intent `RUN_COMMAND` de Termux **solo** para instalar y
arrancar el puente en segundo plano (pasándole el token de sesión). Todo lo
demás va por el puente.

## 6. Componentes

### 6.1 App Android

*Decisión del diseñador (corregible):* **Kotlin + Jetpack Compose**, minSdk 26
(Android 8), interfaz en **español**, pensada primero para **teléfono en
vertical**, que también funcione en horizontal y en tablet.

Pantallas y piezas:

- **Configuración inicial guiada**: comprueba si Termux está instalado (si no,
  enlaza a F-Droid/GitHub); explica y verifica `allow-external-apps`; pide el
  permiso `RUN_COMMAND`; instala el puente; deja elegir qué lenguajes instalar.
  Debe poder retomarse si se interrumpe.
- **Inicio / proyectos**: lista de proyectos, crear (vacío o plantilla por
  lenguaje), clonar con Git, abrir.
- **Espacio de trabajo**: explorador de archivos (cajón lateral), pestañas,
  editor, panel inferior con terminal / salida, botón ▶ Ejecutar, acceso a
  Git y vista previa.
- **Barra de teclas**: Tab, Esc, Ctrl, Alt, flechas, `{ } [ ] ( ) < > ; : " ' = / \ | _ -`
  y deshacer; desplazable horizontalmente; funciona tanto en el editor como en
  la terminal.
- **Panel Git**: archivos cambiados, diff, preparar (stage) / quitar,
  mensaje y commit, push, pull, ramas (cambiar/crear), clonar.
  *Decisión del diseñador:* autenticación por **HTTPS con token personal**,
  válido para cualquier servidor (GitHub, GitLab…); claves SSH quedan para
  después. Los **conflictos** al hacer pull se marcan en el panel y se
  resuelven editando las marcas `<<<<<<<`/`>>>>>>>` en el editor (o desde la
  terminal); no hay pantalla especial de fusión en v1.
- **Gestor de lenguajes**: estado (instalado/versión/espacio) y botón
  instalar/quitar para cada lenguaje, con progreso visible.
- **Ajustes**: tamaño de letra, tema claro/oscuro, credenciales Git, estado del
  puente.

Guardado: autoguardado (al cambiar de pestaña, al salir a segundo plano y con
un intervalo corto) para cumplir el anti-objetivo de no perder trabajo.

### 6.2 Editor de código

*Decisión del diseñador, con condición:* se usa **Monaco** (el editor de
VS Code) **si supera una prueba en teléfono real** con Gboard: escribir,
borrar, seleccionar con el dedo, autocorrección/predicción, pegar. Monaco no
soporta oficialmente móviles y tiene problemas conocidos con teclados
táctiles. **Si no la supera, se usa CodeMirror 6**, que sí está diseñado para
móviles y también tiene cliente LSP. Esta prueba es lo **primero** que se hace
en la implementación porque condiciona todo el editor.

En ambos casos: los archivos del editor se empaquetan dentro del APK (funciona
sin internet), y la comunicación editor ↔ app es por un puente JavaScript del
WebView.

### 6.3 Puente (dentro de Termux)

Servidor local que escucha **solo en `127.0.0.1`** y exige un **token** que la
app genera y pasa al arrancarlo (cualquier app del teléfono puede conectarse a
localhost; el token evita que otra app controle Termux).

Capacidades v1:

- **Archivos**: listar, leer, escribir, crear, renombrar, borrar, y avisar de
  cambios hechos desde fuera (p. ej. un `npm install` o un `git pull`).
- **Terminales**: abrir PTYs reales (con redimensionado, señales/`Ctrl+C`) y
  transmitir su entrada/salida.
- **Procesos**: ejecutar el comando de ▶ Ejecutar con salida en vivo, código
  de salida y posibilidad de detenerlo.
- **Git**: operaciones del panel sobre la CLI de `git`.
- **Lenguajes**: instalar/quitar paquetes de Termux (`pkg`) con progreso.

*Decisión del diseñador:* las terminales y procesos **siguen vivos aunque se
cierre o se salga de la app** (p. ej. `npm run dev` mientras miras Chrome). El
puente es dueño de las sesiones y guarda su salida reciente; al volver, la app
se reengancha y muestra lo ocurrido. Mientras haya procesos corriendo se
mantiene `termux-wake-lock`.

Protocolo: un canal WebSocket con **mensajes multiplexados por tipo de canal**
(archivos, terminal N, proceso N, git, paquetes). Debe permitir añadir más
adelante un tipo de canal **LSP** que retransmita JSON-RPC entre el editor y un
servidor de lenguaje que corre en Termux (pyright o similar, typescript-language-server,
jdtls, clangd, rust-analyzer), sin cambiar el resto.

El puente debe versionarse y la app debe detectar un puente desactualizado y
ofrecer actualizarlo.

### 6.4 Ejecución por lenguaje (▶ Ejecutar)

Detección por defecto (configurable por proyecto):

| Lenguaje | Si hay… | Comando por defecto | Si es un archivo suelto |
|---|---|---|---|
| Python | `requirements.txt` / `pyproject.toml` | ofrecer instalar dependencias; `python <archivo principal>` | `python archivo.py` |
| JavaScript | `package.json` | `npm install` si falta `node_modules`; `npm run dev` o `npm start` | `node archivo.js` |
| Java | `pom.xml` / `build.gradle` | `mvn …` / `gradle run` | `java Archivo.java` |
| C++ | `CMakeLists.txt` / `Makefile` | `cmake --build` / `make` y ejecutar | `clang++ archivo.cpp -o …` y ejecutar |
| Rust | `Cargo.toml` | `cargo run` | `rustc archivo.rs` y ejecutar |

Si al ejecutar se detecta un servidor web escuchando en un puerto, la app
ofrece abrir la **vista previa**.

### 6.5 Paquetes de Termux por lenguaje

- Python: `python` (incluye `pip`)
- JavaScript: `nodejs-lts` (incluye `npm`)
- Java: `openjdk-21`, `maven`, `gradle`
- C++: `clang`, `cmake`, `make`
- Rust: `rust` (incluye `cargo`)
- Siempre: `git` y lo que necesite el puente

## 7. Seguridad y privacidad

- Puente solo en `127.0.0.1`, con token por sesión.
- Credenciales de Git (token personal de GitHub u otro) guardadas de forma
  segura; nunca en texto plano en una carpeta compartida.
- La vista previa web solo permite tráfico sin cifrar hacia `localhost`.

## 8. Lo que queda a criterio del constructor

- Lenguaje en que se escribe el puente (debe funcionar en Termux aarch64,
  tener PTY real y ser fácil de instalar/actualizar), y cómo se instala en
  Termux.
- Emulador de terminal concreto (p. ej. la vista de terminal de Termux como
  biblioteca, o xterm.js en un WebView).
- Formato exacto del protocolo del puente y del archivo de configuración de
  ejecución por proyecto.
- Plantillas de proyecto nuevas por lenguaje.
- Cómo se manejan las credenciales de Git técnicamente.
- Estructura de módulos de la app, pruebas y empaquetado del APK.

## 9. Riesgos

- **Editor y teclado táctil** (mitigado con la prueba de §6.2).
- **Android mata Termux en segundo plano**: usar `termux-wake-lock` mientras
  hay procesos corriendo, reconexión automática y relanzar el puente.
- **Cambios en Termux** (`RUN_COMMAND`, propiedades): aislar esa integración en
  un solo módulo.
- **Espacio y lentitud** al compilar: progreso visible y gestor de lenguajes.
