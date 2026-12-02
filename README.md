<p align="center">
  <img src="docs/imagenes/banner.svg" alt="ColmenIDE: programa de verdad desde tu Android" width="100%">
</p>

<p align="center">
  <a href="https://github.com/beleypy-crypto/ColmenIDE/releases/latest"><img alt="Última versión" src="https://img.shields.io/github/v/release/beleypy-crypto/ColmenIDE?label=versi%C3%B3n&color=F5A800&labelColor=22180C"></a>
  <a href="https://github.com/beleypy-crypto/ColmenIDE/releases"><img alt="Descargas" src="https://img.shields.io/github/downloads/beleypy-crypto/ColmenIDE/total?label=descargas&color=F5A800&labelColor=22180C"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&labelColor=22180C">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white&labelColor=22180C">
  <img alt="Termux" src="https://img.shields.io/badge/funciona%20con-Termux-FFF3D1?labelColor=22180C">
  <a href="LICENSE"><img alt="Licencia MIT" src="https://img.shields.io/badge/licencia-MIT-FFC53D?labelColor=22180C"></a>
</p>

<p align="center">
  <a href="https://github.com/beleypy-crypto/ColmenIDE/releases/latest"><b>⬇️ Descargar el APK</b></a>
  ·
  <a href="https://beleypy-crypto.github.io/ColmenIDE/">Página web</a>
  ·
  <a href="#instalacion">Instalación</a>
  ·
  <a href="#colmenagent">ColmenAgent</a>
  ·
  <a href="#compilar">Compilar</a>
</p>

**ColmenIDE** es un entorno de programación para Android pensado para escribir, ejecutar y versionar código de
verdad desde el teléfono. La app (Kotlin + Jetpack Compose) trabaja junto a [Termux](https://termux.dev) a través
de un **puente** en Python que corre en tu propio teléfono: nada de servidores en la nube.

## ✨ Qué puedes hacer

<p align="center">
  <img src="docs/imagenes/funciones.svg" alt="Funciones: editor, Python, terminal, Git, ColmenAgent y vista previa" width="100%">
</p>

- **Editor** ([Sora Editor](https://github.com/Rosemoe/sora-editor)) con resaltado TextMate, pestañas, buscar y
  reemplazar en todo el proyecto, ir a la línea, sangría por niveles y atajos con teclado físico.
- **Python con ayuda de verdad**: autocompletado, errores mientras escribes, información del símbolo, ir a la
  definición, importar lo que falta, formato y orden de imports (Pyrefly y Ruff, que se instalan desde la app).
- **Terminal** de Termux integrada y botón **▶** para ejecutar el archivo o el proyecto.
- **Git**: estado, diferencias, commits, ramas, historial, push y pull. El token se guarda cifrado.
- **Vista previa** de las páginas web de tu proyecto.
- **Aprende Python**: una plantilla con 12 lecciones cortas, cada una con un reto, para empezar de cero.
- **Explícame este error**: un toque en la terminal o en un problema y ColmenAgent te lo explica en palabras sencillas.
- **Aviso de versión nueva** dentro de la app y botón **Reportar un fallo** (Ajustes → Acerca de).

<a id="colmenagent"></a>
## 🤖 ColmenAgent

Un asistente de IA que **solo lee** tu proyecto: no tiene ninguna herramienta para cambiar archivos ni ejecutar nada.

- Funciona con **OpenRouter**, **NVIDIA NIM**, **OpenAI** o cualquier servicio compatible, con **tu propia clave**
  (guardada cifrada con el Keystore de Android; nunca se muestra).
- Escribe `@` para adjuntar archivos o carpetas, o manda lo que tienes seleccionado en el editor.
- **Proyecto completo**: el modelo explora tu proyecto por su cuenta (lista carpetas, busca, mira funciones y clases,
  lee por partes) y te enseña cada paso.
- **Tus secretos no salen**: nunca envía `.env`, claves, binarios, carpetas generadas ni lo que ignora Git, y te pide
  confirmación antes de mandar mucho.

## 🧩 Cómo funciona

<p align="center">
  <img src="docs/imagenes/como-funciona.svg" alt="La app habla con el puente en Termux por un WebSocket local; el proveedor de IA es opcional" width="100%">
</p>

<a id="instalacion"></a>
## 📲 Instalación

1. Instala **Termux** desde [F-Droid](https://f-droid.org/packages/com.termux/) (la versión de Google Play está
   desactualizada y no sirve).
2. Descarga **`ColmenIDE-x.y.z.apk`** de la [última versión](https://github.com/beleypy-crypto/ColmenIDE/releases/latest)
   e instálalo. Android te pedirá permitir instalar desde el navegador o desde «Archivos».
3. Abre ColmenIDE y sigue la **configuración guiada** de la pantalla **Puente**: te acompaña con los permisos de
   Termux y la instalación de Python y del puente.

Requiere **Android 8.0** o superior.

<a id="compilar"></a>
## 🛠️ Compilar

Necesitas **JDK 17** y el SDK de Android (hay un guion de ayuda en `scripts/instalar-sdk-android.sh`).

```bash
./gradlew :app:assembleDebug          # APK de depuración
./gradlew :app:testDebugUnitTest      # pruebas de la app
cd puente && python -m pytest         # pruebas del puente (Python 3.11+; las pruebas usan «websockets»)
```

El puente se empaqueta solo dentro del APK (`puente/tools/empaquetar.py` genera `puente.pyz`).

## 📁 Estructura

| Carpeta | Qué hay |
|---|---|
| `app/` | La app Android (Kotlin, Jetpack Compose). |
| `puente/` | El puente en Python (solo biblioteca estándar): archivos, terminales, Git, servidores de lenguaje y paquetes por WebSocket local con token. Ver [`puente/README.md`](puente/README.md). |
| `marca/` | Logotipo e iconos. |
| `docs/` | Diseño, especificaciones, listas de prueba e imágenes de este README. |
| `scripts/` | Utilidades de desarrollo (`imagenes-readme.py` regenera estas imágenes). |

## 🔒 Seguridad

- El puente solo escucha en `127.0.0.1` y exige un token en cada conexión.
- Los tokens (puente, Git) y las claves de IA nunca se escriben en claro en disco, registros ni pantalla.
- ColmenAgent no puede escribir ni ejecutar nada.
- El aviso de versión nueva consulta, como mucho una vez al día, la API pública de GitHub, sin enviar ningún dato tuyo.
- «Reportar un fallo» enseña el informe antes de abrir GitHub y le quita las claves, tokens y correos conocidos.

## 🐞 ¿Encontraste un fallo?

Abre un [issue](https://github.com/beleypy-crypto/ColmenIDE/issues) contando el modelo de tu teléfono, la versión de
Android y los pasos para que ocurra. Si tiene que ver con el puente, copia su registro desde **Puente → Copiar registro**.

## ✅ APK oficial

Los APK de *Releases* van firmados con la clave de ColmenIDE. Huella SHA-256 del certificado:
`81:0C:EB:BF:C1:EE:07:0F:3B:B1:24:12:DD:CA:CF:F9:D9:A8:F2:A4:51:1E:32:A8:1E:00:68:E4:7A:81:2F:E0`
(cómo comprobarla y cómo compilar una versión firmada: [`docs/firma.md`](docs/firma.md)).

## 📄 Licencia

[MIT](LICENSE). Las bibliotecas de terceros conservan sus propias licencias (por ejemplo, Sora Editor es LGPL-2.1
y la vista de terminal de Termux es Apache-2.0).
