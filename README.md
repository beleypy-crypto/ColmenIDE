# ColmenIDE

Un IDE de programación para Android, pensado para escribir y ejecutar código de verdad desde el teléfono.
La app (Kotlin + Jetpack Compose) se apoya en [Termux](https://termux.dev) a través de un **puente** en Python
que corre en el propio teléfono y solo escucha en `127.0.0.1`.

## Qué hace

- **Editor de código** ([Sora Editor](https://github.com/Rosemoe/sora-editor)) con resaltado TextMate, pestañas,
  buscar y reemplazar, ir a la línea, sangría por niveles y atajos con teclado físico.
- **Ayuda de lenguaje para Python**: autocompletado, errores al escribir, información del símbolo, ir a la
  definición, importar lo que falta, formato y orden de imports (Pyrefly y Ruff, instalados desde la app).
- **Proyectos y archivos**: crear, abrir, renombrar y borrar; búsqueda en todo el proyecto.
- **Terminal** integrada (la de Termux) y botón ▶ para ejecutar el archivo o el proyecto.
- **Vista previa** de páginas web del proyecto.
- **Git**: estado, diferencias, commits, ramas, historial, push y pull (el token se guarda cifrado con el Keystore).
- **ColmenAgent**, un asistente de IA que **solo lee** tu proyecto (no puede cambiar archivos):
  - Funciona con OpenRouter, NVIDIA NIM, OpenAI o cualquier servicio compatible con la API de OpenAI (tu propia clave).
  - Menciona archivos o carpetas con `@` o envía lo seleccionado en el editor.
  - Modo **«Proyecto completo»**: el modelo explora el proyecto por su cuenta (listar, buscar, ver símbolos, leer por partes) y enseña cada paso.
  - Nunca envía secretos (`.env`, claves), binarios, carpetas generadas ni lo que ignora Git; pide confirmación antes de mandar mucho.
  - Conversaciones guardadas por proyecto; la clave de API va cifrada con el Keystore y nunca se muestra.

## Requisitos

- Android 8.0 (API 26) o superior.
- [Termux](https://f-droid.org/packages/com.termux/) instalado desde F-Droid o GitHub (la versión de Google Play está desactualizada).
- La app guía la configuración de Termux paso a paso (permisos, instalación de Python y del puente).

## Instalar

Descarga el APK de la última versión en [**Releases**](https://github.com/beleypy-crypto/ColmenIDE/releases/latest)
(o compílalo tú mismo) e instálalo; Android te pedirá permitir la instalación desde esa app (el navegador o «Archivos»).
Al abrir ColmenIDE, sigue la configuración guiada de la pantalla **Puente**.

## Compilar

Necesitas JDK 17 y el SDK de Android (hay un guion de ayuda en `scripts/instalar-sdk-android.sh`).

```bash
./gradlew :app:assembleDebug          # APK de depuración
./gradlew :app:testDebugUnitTest      # pruebas de la app
cd puente && python -m pytest         # pruebas del puente (Python 3.11+, necesita «websockets» para las pruebas)
```

El puente se empaqueta solo dentro del APK (`puente/tools/empaquetar.py` genera `puente.pyz`).

## Estructura

| Carpeta | Qué hay |
|---|---|
| `app/` | La app Android (Kotlin, Jetpack Compose). |
| `puente/` | El puente en Python (solo biblioteca estándar): archivos, terminales, Git, servidores de lenguaje y paquetes por WebSocket local con token. Ver [`puente/README.md`](puente/README.md). |
| `marca/` | Logotipo e iconos. |
| `docs/` | Diseño, especificaciones y listas de prueba en el teléfono. |
| `scripts/` | Utilidades de desarrollo. |

## Seguridad

- El puente solo escucha en `127.0.0.1` y exige un token en cada conexión.
- Los tokens (puente, Git) y las claves de IA nunca se escriben en claro en disco, registros ni pantalla.
- ColmenAgent no tiene ninguna herramienta que escriba o ejecute nada.

## Licencia

[MIT](LICENSE). Las bibliotecas de terceros conservan sus propias licencias (por ejemplo, Sora Editor es LGPL-2.1
y la vista de terminal de Termux es Apache-2.0).
