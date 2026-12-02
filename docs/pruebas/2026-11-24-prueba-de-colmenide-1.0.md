# Prueba de ColmenIDE 1.0

Esta lista sirve para probar toda la app en tu Galaxy Tab A9+. No hace falta
hacerla de una vez: marca cada fila con ✅ o ❌. Si algo falla, abre la pantalla
**Puente** (el punto de color de Inicio), pulsa **Copiar registro** y pégalo en
el chat junto con el número de la fila.

## 0. Instalar

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 0.1 | Instala `ColmenIDE-1.0.0.apk` encima de la versión anterior (sin desinstalar) | Se instala sin perder la configuración | |
| 0.2 | Abre ColmenIDE | Aparece el paso nuevo **Elige tus lenguajes** (paso 9 de 9). La primera vez se actualiza el puente a la 0.1.1: si tenías terminales abiertas en Termux, se cierran (solo esta vez) | |
| 0.3 | En ese paso, instala **JavaScript** (o el que quieras) y luego pulsa **Terminar** | Ves la salida de la instalación; al acabar dice «JavaScript instalado.» | |

Consejo: Java, C++ y Rust ocupan bastante (350–600 MB cada uno). Instálalos
cuando los vayas a usar, desde **Ajustes → Lenguajes**.

## 1. Inicio y proyectos

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 1.1 | Mira la parte de arriba | «ColmenIDE», el estado del puente con un punto verde «Conectado» y el engranaje de Ajustes | |
| 1.2 | **Nuevo proyecto** → nombre `hola py` → plantilla **Python** | Se abre el proyecto con `main.py` | |
| 1.3 | Vuelve atrás y crea `web react` con **React con Vite** | Se crea con `package.json`, `src/App.jsx`… | |
| 1.4 | Intenta crear un proyecto llamado `.oculto` o `a/b` | No deja: explica por qué | |
| 1.5 | Menú «⋮» de un proyecto → **Renombrar** y luego **Borrar** | Funcionan; borrar pide confirmación con el nombre | |

## 2. Explorador y editor

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 2.1 | En la tablet, el explorador está fijo a la izquierda; toca el icono de menú para ocultarlo y mostrarlo | Se oculta y vuelve | |
| 2.2 | Mantén pulsada la carpeta `src` → **Nuevo archivo aquí** → `util.py` | Se crea y se abre en una pestaña | |
| 2.3 | Escribe código con el Teclado Samsung (y Gboard si lo tienes): `def suma(a, b):` + Enter | Sin letras duplicadas ni autocorrección; sangría automática; el cierre `)` se salta si ya está | |
| 2.4 | Mira el resaltado en Python, JavaScript (`App.jsx`), JSON, HTML y CSS | Cada uno con sus colores | |
| 2.5 | Con el teclado abierto, usa la barra de teclas: Tab, flechas, `{ }`, Inicio/Fin, ↶ ↷ | Funcionan; la barra se desliza de lado | |
| 2.6 | Pulsa **Ctrl** en la barra y luego `z` en el teclado | Deshace. **Ctrl** + `f` abre Buscar | |
| 2.7 | **Buscar y reemplazar**: busca una palabra, usa ↑ ↓, «Uno» y «Todos»; prueba «.*» con `(` | Cuenta «1 de N»; con `(` y «.*» avisa de que la expresión no es válida | |
| 2.8 | Abre varias pestañas, cámbialas y ciérralas con «×» | La activa se ve en ámbar; «●» si no está guardado | |
| 2.9 | Abre una imagen o un archivo binario (si tienes uno) | Explica que no es texto, sin cerrarse | |

## 3. Guardado sin perder nada

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 3.1 | Escribe algo y espera 2 s | Arriba pasa de «Sin guardar» a «Guardado» | |
| 3.2 | Escribe algo y, enseguida, cierra ColmenIDE desde Recientes. Ábrela y entra en el proyecto | El archivo se reabre solo con el aviso «Se recuperaron cambios…» y tu texto | |
| 3.3 | Con un archivo abierto (sin cambios), cámbialo desde la terminal: `echo "# hola" >> main.py` | El editor se actualiza solo en 1–2 s | |
| 3.4 | Escribe en un archivo y, sin esperar, cámbialo desde la terminal | Aparece «Este archivo cambió fuera del editor…» con «Usar la del disco» / «Conservar la mía» | |
| 3.5 | Renombra la carpeta que contiene un archivo abierto | La pestaña sigue al archivo con el nombre nuevo | |

## 4. Terminal

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 4.1 | Botón **Terminal** de la barra de arriba (una vez: media pantalla; otra: completa; otra: oculta) | El panel cambia de tamaño | |
| 4.2 | «+» → toca la terminal y escribe `ls -la` + Enter | Sale el listado con colores | |
| 4.3 | Escribe `python3` y prueba `print("ñ 😀")`; luego **Ctrl** (barra) + `d` | Se ve bien; Ctrl+D sale de Python | |
| 4.4 | Lanza `top` y pulsa **Ctrl** + `c` | Se detiene | |
| 4.5 | Usa las flechas ↑ ↓ de la barra en la terminal | Recorren el historial de órdenes | |
| 4.6 | Arrastra hacia abajo con el dedo en una terminal con mucha salida (`seq 1 2000`) | Se ve lo anterior; al escribir vuelve abajo | |
| 4.7 | Deja `ping -c 60 127.0.0.1` corriendo, sal a la pantalla de inicio de Android 1 minuto y vuelve | Sigue corriendo y no falta salida | |
| 4.8 | Copiar y Pegar del panel | Copia todo el texto; pega en la terminal | |

## 5. ▶ Ejecutar

| # | Proyecto | Qué debe pasar | ✅ / ❌ |
|---|----------|----------------|:------:|
| 5.1 | `hola py` (Python), con `main.py` abierto, pulsa ▶ | Pestaña «▶ main.py» con «¡Hola desde ColmenIDE!» y «Terminó bien (código 0)» | |
| 5.2 | Un script que pide datos: `nombre = input("¿Nombre? ")` + `print(nombre)` | Puedes escribir la respuesta en la terminal | |
| 5.3 | Proyecto **JavaScript (Node.js)** | `node index.js` muestra el saludo | |
| 5.4 | Proyecto **Web con Express** | La primera vez hace `npm install`; luego aparece «Hay una web en marcha en http://127.0.0.1:3000» | |
| 5.5 | Toca **Ver la vista previa** | Se ve la página con el saludo | |
| 5.6 | Proyecto **React con Vite** | `npm install` y `npm run dev`; la vista previa muestra el contador y funciona al tocarlo | |
| 5.7 | Proyecto **Web estática** | Arranca un servidor en el puerto 8000 y la vista previa enseña la página | |
| 5.8 | **Detener** en un proceso que sigue vivo (p. ej. el servidor de Vite) | Se para | |
| 5.9 | Proyecto **Java** (con Java instalado) | Compila y muestra el saludo | |
| 5.10 | Proyecto **C++** (con C++ instalado) | CMake compila y ejecuta `./build/main` | |
| 5.11 | Proyecto **Rust** (con Rust instalado) | `cargo run` compila y ejecuta | |
| 5.12 | Un archivo suelto con espacios en el nombre, p. ej. `mi script.py` | Se ejecuta sin errores de comillas | |
| 5.13 | En la vista previa, toca un enlace a una web de internet | Se abre en el navegador del teléfono, no dentro de ColmenIDE | |

## 6. Git

Para esto necesitas un repositorio en GitHub (puede ser vacío) y un **token
personal**: en GitHub, Settings → Developer settings → Personal access tokens →
«Fine-grained», con permiso de escritura en ese repositorio.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 6.1 | **Ajustes → Cuenta de Git**: servidor `github.com`, tu usuario y el token | Se guarda; el token no se vuelve a mostrar (solo se envía a ese servidor y por HTTPS) | |
| 6.2 | En Inicio, **Clonar** → pega la dirección `https://github.com/…/….git` | Se ve el progreso y se abre el proyecto | |
| 6.3 | Cambia un archivo y abre **Git** (icono de rama, o menú «⋮» → Git) | El archivo aparece en «Cambios» | |
| 6.4 | Tócalo | Se ve el diff en verde y rojo | |
| 6.5 | **Preparar**, escribe un mensaje y **Hacer commit** | Si es la primera vez, pide nombre y correo y luego hace el commit | |
| 6.6 | **Push** | La salida dice que subió; en GitHub se ve el commit | |
| 6.7 | Cambia algo en GitHub (web) y pulsa **Pull** | Llega el cambio y el editor lo muestra | |
| 6.8 | Toca la rama → crea `prueba` → vuelve a `main` | Cambia de rama | |
| 6.9 | En un proyecto sin Git, abre Git | «Este proyecto todavía no usa Git» con **Iniciar Git** | |
| 6.10 | Borra la cuenta en Ajustes y haz Push | Termina con un aviso que explica que falta usuario y token (no se queda colgado) | |
| 6.11 | Provoca un conflicto (cambia la misma línea en GitHub y en la tablet) y haz Pull | El archivo sale «En conflicto»; lo arreglas en el editor, «Marcar como resuelto» y «Hacer commit» termina la fusión | |
| 6.12 | **Clonar** un repositorio grande y pulsa **Cancelar** | Se detiene y no deja una carpeta a medias | |

## 7. Lenguajes y ajustes

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 7.1 | **Ajustes → Lenguajes** | Los cinco lenguajes con su estado; Python dice «Lo usa ColmenIDE» | |
| 7.2 | Instala uno, sal de la app a mitad y vuelve | Sigue instalando y al acabar avisa | |
| 7.3 | Quita uno que no uses | Pide confirmación y lo quita | |
| 7.4 | **Ajustes → Tamaño de letra** | El editor y la terminal cambian de tamaño | |
| 7.5 | **Tema → Claro**, luego **El del teléfono** | Toda la app y el editor cambian de colores; todo se lee bien (títulos, «Instalado», avisos) | |
| 7.6 | Instala un lenguaje y pulsa **Cancelar** a mitad | Se detiene y lo avisa | |

## 8. Resistencia

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 8.1 | Bloquea la tablet 5 minutos con un servidor corriendo y desbloquéala | Se reconecta sola; el servidor sigue y la terminal tiene toda la salida | |
| 8.2 | Cierra Termux desde Recientes | ColmenIDE vuelve a arrancar el puente al reconectar | |
| 8.3 | Reinicia la tablet y abre ColmenIDE | Se conecta sola (las terminales anteriores ya no existen; es normal) | |
| 8.4 | Gira la tablet con el teclado abierto | No se pierde nada; la terminal se ajusta al ancho | |

## 9. Novedades de la 1.1

> La 1.2 cambió Pyright por Pyrefly: las filas 9.9–9.13 están **sustituidas por la sección 10**.

Instala `ColmenIDE-1.1.0.apk` encima. La primera vez el puente se actualiza a la 0.1.2
(si tenías terminales abiertas en Termux, se cierran solo esta vez).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 9.1 | En un `.py`, escribe `def f():` + Enter y pulsa borrar (⌫) | Se quita la sangría de 4 en 4 espacios; la línea no desaparece | |
| 9.2 | Abre la terminal y pulsa la **X** de su cabecera | El panel se oculta; las terminales siguen vivas al volver a abrirlo | |
| 9.3 | **Ajustes → Lenguajes**: Python dice si falta **uv**; pulsa Instalar si hace falta | Se instala uv | |
| 9.4 | Crea un proyecto **Python** nuevo | Tiene `pyproject.toml`; al momento aparece `.venv` (se crea con `uv sync`) | |
| 9.5 | Abre una terminal en ese proyecto | Se escribe sola `source .venv/bin/activate` y el indicador muestra `(.venv)` | |
| 9.6 | En la terminal: `uv add requests` y en `main.py` pon `import requests`; pulsa ▶ | Se instala con uv y ▶ (`uv run main.py`) lo ejecuta sin error | |
| 9.7 | Proyecto viejo con `requirements.txt` sin `.venv`: pulsa ▶ | Pregunta si instalar; con «Instalar y ejecutar» crea `.venv` con uv y usa `uv pip install` | |
| 9.8 | Menú «⋮» → **Entorno de Python (uv)** | Crea o sincroniza el `.venv` en una pestaña de la terminal | |
| 9.9 | **Ajustes → Lenguajes → Ayuda para Python → Instalar** (sustituida en la 1.2: ver la sección 10) | Instalaba Ruff, Node, npm y Pyright; al acabar dice «Ayuda para Python instalado.» | |
| 9.10 | Abre un `.py` y escribe `x: int = "hola"` | En 1–3 s aparece un subrayado rojo y arriba un triángulo «Problemas»; al tocarlo ves «Línea N: …» y, al tocar el problema, el cursor va allí | |
| 9.11 | Escribe `import os` y en otra línea `os.pa` | Salían sugerencias de Pyright (`path`, `pardir`…); tocar una la escribe | |
| 9.12 | Escribe `import requests` en el proyecto de 9.6 | No marca error (se comprueba en la sección 10 con Pyrefly) | |
| 9.13 | Sin la ayuda instalada, abre un `.py` | Aviso una vez: «…instala «Ayuda para Python» en Ajustes → Lenguajes». Se siguen sugiriendo palabras del archivo | |
| 9.14 | **Ajustes → Lenguajes → JavaScript** | Ahora incluye `npm`; si dice «no instalado», instálalo otra vez (antes npm podía faltar) | |

## 10. Novedades de la 1.2 (editor de Python completo)

Instala `ColmenIDE-1.2.0.apk` encima. El puente se actualiza a la 0.1.3 (las terminales
abiertas en Termux se cierran solo esta vez). **Pyright ya no se usa**: ahora son **Pyrefly**
y **Ruff**, que se instalan con `pkg` (sin Node ni npm).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 10.1 | **Ajustes → Lenguajes → Ayuda para Python → Instalar** (≈ 80 MB) | Instala `pyrefly` y `ruff`; al acabar dice «Ayuda para Python instalado.» | |
| 10.2 | Si falla, mira la tarjeta «Qué dijo pkg» | Se ve la salida del error (y puedes **Copiar**) | |
| 10.3 | Abre `test.py` en un proyecto sin `.venv` | Aparece `.venv` solo (se crea con uv) y los errores salen en 1–3 s | |
| 10.4 | Escribe `import langchain` (sin tenerlo instalado) | Subrayado rojo; en «Problemas» dice «Cannot find module `langchain`» | |
| 10.5 | Toca ese problema → **Instalar con uv** (revisa el nombre) | Se instala en una pestaña; al terminar el error desaparece **sin cerrar el archivo** | |
| 10.6 | Escribe `imp` | Sale `import` en la lista; también `from`, `def`… | |
| 10.7 | Escribe `os.` y luego `os.pa` | Salen `path`, `pardir`…; tocar una la escribe | |
| 10.8 | Escribe `Pa` y elige `Path` (de `pathlib`) | Escribe `Path` **y añade `from pathlib import Path` arriba**; «deshacer» quita las dos cosas | |
| 10.9 | Escribe `import ` o `from os import ` | Salen nombres de módulos / de `os` sin escribir nada más | |
| 10.10 | Tras instalar un paquete con `uv add paquete` en la terminal, escribe `import paquete` | No marca error (Pyrefly ve el `.venv` nuevo) | |
| 10.11 | Imports sin usar: toca el problema | Ofrece «Remove unused import»; al aplicarlo se quita la línea | |
| 10.12 | Menú «⋮» → **Dar formato (Ruff)** con código mal espaciado (`x=1`, `def f( a,b ):`) | Queda `x = 1`, `def f(a, b):` | |
| 10.13 | Menú «⋮» → **Ordenar imports** y **Arreglar todo (Ruff)** | Ordena / quita lo que sobra | |
| 10.14 | Cursor sobre `print` → menú «⋮» → **Información del símbolo** | Ventana con el tipo y la documentación | |
| 10.15 | Cursor sobre una función tuya → **Ir a la definición** | El cursor salta a su `def` (si es de otro archivo del proyecto, lo abre) | |
| 10.16 | Sin la ayuda instalada, escribe `imp` o `pri` | Aun así salen `import`, `print`… (palabras clave de Python) | |

## 11. Novedades de la 1.3 (moverse por el proyecto)

Instala `ColmenIDE-1.3.0.apk` encima. El puente se actualiza a la 0.1.4 (las terminales
abiertas en Termux se cierran solo esta vez).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 11.1 | Menú «⋮» → **Abrir archivo por nombre** y escribe unas letras (p. ej. `mpy`) | La lista se filtra al momento; el archivo cuyo **nombre** casa sale primero. Tocarlo (o Intro) lo abre | |
| 11.2 | Menú «⋮» → **Buscar en el proyecto** y escribe una palabra que esté en varios archivos | Salen los resultados agrupados por archivo, con su número de línea. `.venv`, `node_modules` y similares no salen | |
| 11.3 | Toca un resultado | Abre el archivo con el cursor justo en la palabra (también si antes en la línea hay acentos o emoji) | |
| 11.4 | Prueba **Aa** (mayúsculas), **ab** (palabra completa) y **.\*** (expresión regular); escribe `(` con **.\*** activado | Los resultados cambian según la opción; con `(` dice «La expresión regular no es válida» y no se cuelga | |
| 11.5 | **Reemplazar…** → escribe el reemplazo → **Reemplazar en todos los archivos** con un archivo abierto **sin guardar** | Pide confirmación; mientras trabaja dice «Reemplazando…» y no deja pulsar otra vez; luego cambia los archivos y la pestaña abierta muestra el texto nuevo, **sin aviso de conflicto** y sin perder lo que habías escrito | |
| 11.6 | En un `.py`, menú «⋮» → **Funciones y clases** | Lista las clases, sus métodos (con sangría) y las funciones; tocar una lleva el cursor allí. En JavaScript, Java, Kotlin, C/C++ y Rust también funciona | |
| 11.7 | Selecciona varias líneas → menú «⋮» → **Comentar o descomentar** | Pone `#` (o `//`) a todas; repetirlo los quita; «deshacer» lo revierte de una vez | |
| 11.8 | Ejecuta un programa de Python con un error; en la terminal, toca la línea `File "…main.py", line N` | Se abre `main.py` con el cursor en la línea N (sin abrir el teclado). Igual con `ruta:línea:columna` de Ruff, gcc o Rust | |
| 11.9 | Toca en la terminal una línea normal (sin error) | Se abre el teclado como siempre | |
| 11.10 | Con un **teclado físico**: Ctrl+S, Ctrl+P, Ctrl+F, Ctrl+Mayús+F, Ctrl+Mayús+O, Ctrl+W, Ctrl+Tab, Ctrl+/, F5, F12 y Ctrl+` | Guardar, abrir por nombre, buscar, buscar en el proyecto, funciones, cerrar pestaña, cambiar de pestaña, comentar, ejecutar, ir a la definición y mostrar/ocultar la terminal. En teclado español, comentar es **Ctrl+Mayús+7** (donde está la «/») | |
| 11.11 | Con el teclado físico y el foco **en la terminal**: Ctrl+W, Ctrl+P, Ctrl+C | Hacen lo de bash (borrar palabra, comando anterior, cortar el programa), no los atajos del editor. F5 y F12 sí son de ColmenIDE también ahí | |

## 12. Novedades de la 1.4 (temas, Pyright y lenguajes ordenados)

Instala `ColmenIDE-1.4.0.apk` encima. El puente se actualiza a la 0.1.5 (las terminales abiertas en Termux se cierran solo esta vez).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 12.1 | **Ajustes → Lenguajes** | Una lista de lenguajes (Python ›, JavaScript ›…). Ya no hay «Ayuda para Python» suelta | |
| 12.2 | Toca **Python ›** | Arriba «Lenguaje» con su botón; abajo «Complementos» con **Pyright**, **Ruff** y **Pyrefly**, cada uno con su Instalar/Quitar | |
| 12.3 | Instala **Pyright** (≈ 90 MB; hace `pkg install nodejs-lts` y `uv tool install pyright`) | Termina con «Pyright instalado.» Si falla, la tarjeta muestra qué dijo | |
| 12.4 | Instala **Ruff** | «Ruff instalado.» (Pyrefly es opcional) | |
| 12.5 | Abre un `.py`; en la barra de abajo mira el motor | Dice **Pyright**. Errores de tipos subrayados y «Problemas» con su número | |
| 12.6 | Escribe `imp`, `os.`, `Pa` y elige `Path` | Salen sugerencias; `Path` añade `from pathlib import Path` arriba | |
| 12.7 | Escribe una llamada, p. ej. `print(` o `open(` | Aparece una barra con la firma `open(file, mode…)` y el parámetro actual resaltado; se mueve al escribir la coma | |
| 12.8 | **⋮ → Ir a símbolo del proyecto** (o Ctrl+T) y escribe parte del nombre de una función de otro archivo | Lista de funciones y clases de todo el proyecto; tocar una abre ese archivo en su línea | |
| 12.9 | Cursor sobre una función → **⋮ → Buscar usos** (Mayús+F12) | Lista de archivos y líneas donde se usa; tocar uno va allí | |
| 12.10 | Cursor sobre una función usada en 2 archivos → **⋮ → Renombrar símbolo** (F2) → nombre nuevo | Se cambia en todos los archivos. En el archivo abierto, «deshacer» lo revierte | |
| 12.11 | **Ajustes → Python** → «Revisar todo el proyecto» activado; mete un error de tipos en un archivo **cerrado** | Sale en «Problemas»… cuando abres ese archivo o en la lista de problemas del proyecto; nunca salen problemas de `.venv` | |
| 12.12 | **Ajustes → Python → Nivel de comprobación → Estricto** | Salen más avisos (falta de tipos). Volver a «Estándar» los quita | |
| 12.13 | **Ajustes → Python → Motor → Pyrefly** (si lo instalaste) | La barra de estado pasa a «Pyrefly» sin reiniciar la app | |
| 12.14 | Con Pyright instalado, `import langchain` sin tenerlo | Error «Import "langchain" could not be resolved»; tocarlo ofrece **Instalar con uv** | |
| 12.15 | Barra de abajo en un archivo | Muestra ⊗ errores ⚠ avisos (tocarla abre «Problemas»), «Ln, Col», el motor y el lenguaje | |
| 12.16 | Debajo de las pestañas | Migas de pan: proyecto › carpeta › archivo › clase › función; tocar la última abre «Funciones y clases» | |
| 12.17 | **Ajustes → Colores de la app** → Tema oscuro → **Monokai** | Toda la app cambia a la vez: interfaz, código y terminal | |
| 12.18 | Prueba **VS Code Oscuro**, **Dracula**, **Nord**, **GitHub Claro**, **Solarized Claro** | Todo se lee bien (texto, botones, errores, terminal) en cada uno | |
| 12.19 | Con una terminal abierta, cambia de tema | La terminal cambia de color sin cerrarla | |
| 12.20 | Modo «El del teléfono» | Usa tu tema oscuro o claro según el modo del móvil | |
| 12.21 | **Ajustes → Letra del código → Fira Code** | El editor y la terminal cambian de letra; `->` y `!=` salen unidos | |

## 13. Prueba completa en la tableta (1.4.1)

Instala `ColmenIDE-1.4.1.apk` encima (puente 0.1.6). Esta lista junta lo más importante de las secciones 11 y 12 **en el orden en que conviene probarlo**: si algo de los primeros pasos falla, lo demás depende de eso. Si un paso falla, anota el número y, si puedes, **copia el informe** del paso 13.1.

**A. Que Python funcione (lo primero)**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 13.1 | **Ajustes → Python → Comprobar la instalación** | Lista Node, uv, Pyright, Ruff y Pyrefly con ✓ y su versión, o ✗ con lo que hay que instalar. **Copiar informe** copia el texto | |
| 13.2 | Si falta algo: **Ajustes → Lenguajes → Python** e instala **Pyright** y **Ruff** | Terminan con «instalado». Vuelve a 13.1: todo ✓ | |
| 13.3 | Abre un `.py` con `import os` y `x: int = "a"` | En 1–3 s sale el error de tipos; la barra de abajo dice **Pyright** | |
| 13.4 | Escribe `imp`, `os.`, `Pa` (elige `Path`) | Sugerencias; `Path` añade `from pathlib import Path` | |
| 13.5 | Escribe `open(` | Barra con la firma y el parámetro resaltado; en el segundo, `open(f, ` resalta el segundo | |

**B. Moverse por el proyecto**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 13.6 | **⋮ → Buscar en el proyecto**, una palabra de varios archivos; toca un resultado | Abre el archivo con el cursor en la palabra | |
| 13.7 | **⋮ → Reemplazar…** en todo el proyecto con un archivo abierto sin guardar | Pide confirmación; la pestaña muestra el texto nuevo, sin conflicto | |
| 13.8 | **⋮ → Abrir archivo por nombre** (o Ctrl+P) | Filtra mientras escribes; abre el elegido | |
| 13.9 | Escribe rápido varias líneas largas en un archivo grande | El editor sigue fluido (sin tirones al teclear ni al mover el cursor) | |
| 13.10 | Ejecuta un programa con un error y toca la línea `File "…", line N` en la terminal | Abre el archivo en esa línea | |

**C. Código inteligente en varios archivos**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 13.11 | Una función usada en 2 archivos → **⋮ → Buscar usos** | Lista con los 2 archivos; tocar uno va allí | |
| 13.12 | La misma función → **⋮ → Renombrar símbolo** | Cambia en los 2 archivos. En el abierto, «deshacer» lo revierte. **Después, vuelve a renombrarla otra vez**: debe cambiar también en el otro archivo (antes se quedaba sin cambiar) | |
| 13.13 | Renombrar y, antes de que acabe, seguir escribiendo | Avisa «Seguiste escribiendo mientras tanto» y no cambia nada | |
| 13.14 | **Ajustes → Python → Revisar todo el proyecto** activo; abre «Problemas» → **Todo el proyecto** | Lista por archivo, aunque estén cerrados; nunca salen archivos de `.venv` | |
| 13.15 | Cambia **Nivel de comprobación** a Estricto y de vuelta a Estándar | Salen y desaparecen avisos sin reiniciar la app | |

**D. Apariencia y teclado**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 13.16 | **Ajustes → Colores de la app** → prueba Monokai, VS Code Oscuro, Dracula, GitHub Claro | Interfaz, código y terminal cambian a la vez y todo se lee | |
| 13.17 | Con una terminal abierta, pon el móvil en modo oscuro/claro (con «El del teléfono») | La terminal cambia de fondo y de texto, sin cerrarla | |
| 13.18 | **Ajustes → Letra del código → Fira Code** | Cambia en editor y terminal; `->` y `!=` salen unidos | |
| 13.19 | Teclado físico: Ctrl+S, Ctrl+P, Ctrl+Mayús+F, Ctrl+T, F2, F12, Ctrl+/ (en español: Ctrl+Mayús+7), F5 | Cada uno hace lo suyo. En la terminal, Ctrl+W/P y F2 son de bash/programas | |

## 14. Novedades de la 1.5 (ColmenAgent: chat de IA que lee tu proyecto)

Instala `ColmenIDE-1.5.0.apk` encima (el puente sigue en 0.1.6). Necesitas una **clave de API** de OpenRouter, NVIDIA NIM, OpenAI u otro servicio compatible. ColmenAgent **solo lee**: no cambia tus archivos. Las respuestas y la lista de modelos vienen del proveedor, así que si algún paso falla por la red o por la clave, anota el mensaje que sale (nunca debe mostrar tu clave).

**A. Conectar un proveedor**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 14.1 | En un proyecto, toca el icono del robot (en el teléfono: **⋮ → ColmenAgent (IA)**) | En la tableta se abre un panel a la derecha del editor; en el teléfono ocupa la pantalla. Dice «Conecta un proveedor de IA» | |
| 14.2 | **Configurar** → elige **OpenRouter** → pega tu clave → **Guardar clave** | El campo se vacía, aparece «Clave guardada» y la clave no se ve en ningún sitio | |
| 14.3 | Cierra el diálogo y toca el botón del modelo | Sale la lista de modelos del proveedor (leída de su API), con buscador y etiquetas (razona, herramientas, tamaño) | |
| 14.4 | Elige un modelo que **razone** y luego uno que no | Con el primero aparecen **Bajo / Medio / Alto**; con el segundo no | |
| 14.5 | Repite 14.2–14.3 con **NVIDIA NIM** y con **OpenAI** (si tienes claves) | Cada proveedor guarda su propia clave y su propio modelo elegido | |
| 14.6 | **Otro (URL)**: escribe la dirección de un servicio compatible (p. ej. Groq o Ollama en tu red) | Lista sus modelos; la clave es opcional | |

**B. Preguntar y leer respuestas**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 14.7 | Pregunta algo sin archivos («explícame qué es una lista en Python») | La respuesta va apareciendo poco a poco, con **negritas, listas y tablas** bien pintadas | |
| 14.8 | Pide un ejemplo de código | El bloque sale con los **colores de tu tema del editor** y el nombre del lenguaje. **Copiar** lo pone en el portapapeles (pégalo en el editor) | |
| 14.9 | Pregunta algo largo y toca **Detener** | Se corta enseguida y lo recibido se queda guardado | |
| 14.10 | Pon una clave mala a propósito | Mensaje claro («no aceptó la clave») sin mostrar la clave; **Reintentar** funciona tras corregirla | |
| 14.11 | Quita el wifi y pregunta | Mensaje de falta de conexión, sin cerrarse la app | |

**C. Archivos con @**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 14.12 | Escribe `@` y luego unas letras de un archivo | Sale una lista que se filtra por cada término; al elegir se escribe `@ruta` en **azul** | |
| 14.13 | Pregunta «¿qué errores ves en @main.py?» | Responde sobre ese archivo y bajo la respuesta pone «Leyó 1 archivo» | |
| 14.14 | Menciona una **carpeta** (`@src/`) | Lee los archivos de dentro, uno a uno, en orden | |
| 14.15 | Marca un trozo de código en el editor y pregunta «¿qué hace @Seleccionado?» (o toca **Seleccionado**) | Contesta sobre lo marcado; sin marca, usa el archivo abierto | |
| 14.16 | Menciona 4 o más archivos | Antes de enviar pregunta «¿Enviar estos archivos?» con la lista y los tokens aproximados | |
| 14.17 | Menciona un `.env` (o una clave `.pem`) | **No se envía**: el aviso dice que puede tener claves; `.env` ni aparece al escribir `@` | |
| 14.18 | Menciona una carpeta que tiene archivos del `.gitignore`, imágenes o `node_modules` | Esos archivos no se envían (el aviso los nombra) | |
| 14.19 | Edita un archivo sin guardar y pregúntale a la IA por él | Lee lo que ves en pantalla, no la copia vieja del disco | |
| 14.20 | En la configuración baja el tope de tokens y menciona un archivo grande | Lo recorta o lo deja fuera y lo avisa | |

**D. Conversaciones**

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 14.21 | Menú de conversaciones → **Nueva conversación**, pregunta algo, y vuelve a la anterior | Cada una conserva sus mensajes; el título es tu primera pregunta | |
| 14.22 | Cierra la app del todo y ábrela | Las conversaciones siguen; se abre la última | |
| 14.23 | Cambia a otro proyecto | Tiene sus propias conversaciones | |
| 14.24 | Renombra el proyecto desde el inicio | Sus conversaciones lo siguen | |
| 14.25 | Borra una conversación (icono de papelera en el menú) | Desaparece y pasa a la más reciente | |

## 15. Arreglos de la 1.5.1 (puente estable y chat que responde al instante)

Instala `ColmenIDE-1.5.1.apk` encima. Trae el **puente 0.1.7**: la app lo actualiza sola la primera vez (puede tardar unos segundos; ve a **Puente** si quieres verlo).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 15.1 | Abre un proyecto, déjalo abierto 10 minutos (pantalla encendida y también con la pantalla apagada un rato) y mira **Puente** | Sigue «Conectado» sin cortarse y reconectarse una y otra vez | |
| 15.2 | En **Puente → Probar** | Todos los pasos en ✅ (antes salía «El puente no respondió a tiempo») | |
| 15.3 | Si aun así se corta: **Puente → Ahorro de batería** y **Ajustes de Termux**; pon ColmenIDE y Termux en «Sin restricciones» y fíjalas en recientes | Deja de cortarse | |
| 15.4 | ColmenAgent: escribe una pregunta sin `@` y envía | **Al instante** aparece tu mensaje y «Pensando…», aunque el puente vaya mal | |
| 15.5 | Pregunta con `@archivo` | Sale «Leyendo los archivos…» un momento; si pasas de unos segundos, **Detener** corta de verdad y no se envía nada | |
| 15.6 | Escribe `@` | Lista de archivos. Si no se pudo leer (puente caído) lo dice y hay botón **Reintentar**; si nada coincide dice «Ningún archivo coincide» | |
| 15.7 | Pregunta con `@archivo` con el puente caído | Se envía la pregunta y avisa que las menciones no se adjuntaron | |

## 16. Arreglos de la 1.5.2 (el puente ya no se mata a sí mismo)

Instala `ColmenIDE-1.5.2.apk` encima (puente 0.1.8). El puente se actualiza solo la primera vez. Lo que se vio en tu registro: el puente se quedaba parado unos 50 segundos (casi siempre después de que arrancaba Pyright), la app lo daba por muerto, lo **reinstalaba** (cerrando terminales y servidores de lenguaje) y vuelta a empezar.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 16.1 | Abre un proyecto de Python (el mismo de antes) y trabaja 5 minutos con el editor y el chat | El puente no se reinstala solo; en **Puente → Ver registro** no se repite «Instalando el puente» | |
| 16.2 | **Ajustes → Python** | «Revisar todo el proyecto» viene **apagado** (menos CPU y memoria). Actívalo solo si tu teléfono lo aguanta | |
| 16.3 | Si el puente se queda dormido de nuevo | La app espera y lo reconecta sin reinstalarlo; el registro dice «Resultado de arrancar: …» | |
| 16.4 | Si aun así se corta: **Puente → Copiar registro** y pégalo | El registro del puente ahora dice «El puente estuvo parado N s» y «Wake lock: … código N»: con eso se ve si lo duerme el teléfono | |

## 17. Arreglo de la 1.5.3 (que el teléfono no aparque Termux)

Tu registro de la 1.5.2 lo confirmó: el puente corre unos 5 segundos tras cada arranque y luego **se queda parado entre 28 y 46 segundos** («El puente estuvo parado N s»), hasta que algo lo despierta. Es el teléfono aparcando Termux, no un fallo del puente. La 1.5.3 mantiene ColmenIDE enlazada a Termux mientras la app está a la vista para que no lo considere aparcado. **Es un arreglo experimental**: depende de cómo gestione tu teléfono la batería.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 17.1 | Instala encima, abre un proyecto y trabaja 5 minutos (editor, terminal y chat) con la pantalla encendida | **Puente → Ver registro** no muestra «No se pudo conectar» ni «Conectando» repetidos; el puente sigue «Conectado» | |
| 17.2 | **Puente → Probar** | Todos los pasos en ✅ | |
| 17.3 | Si sigue parándose, copia el registro (el del puente ahora dice «El puente estuvo parado N s») y dime la **marca y modelo** del teléfono | Con eso se ve qué ajuste de batería de tu teléfono lo aparca | |

## 18. Diagnóstico y ajustes de la 1.5.4 (por qué Android congela el puente)

Instala `ColmenIDE-1.5.4.apk` encima (puente 0.1.9). Con tu registro y lo que dice la documentación de Android: el sistema **congela** los procesos «aparcados» (en caché) unos 10 segundos después, y al congelarlos también corta sus conexiones. El puente ahora escribe en su registro si Android lo ve «en caché» (oom_adj 900 o más) y si está congelado.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 18.1 | **Opciones de desarrollador** (en Ajustes → Acerca del teléfono, toca 7 veces «Número de compilación»; o el botón en **Puente**) → desactiva **«Suspender ejecución de apps en caché»** y activa **«Desactivar restricciones de procesos secundarios»** | Es el arreglo más directo: con eso el puente deja de congelarse | |
| 18.2 | Reinicia el teléfono, abre ColmenIDE y trabaja 5 minutos | **Puente** sigue «Conectado» sin cortes | |
| 18.3 | **Puente → Copiar registro** y pégamelo | En «Registro de ColmenIDE» sale «Enlace con Termux: sí» o «no»; en el del puente, «Proceso del puente: oom_adj=…» | |

## 19. Arreglo de la 1.5.5 (código «escapado» de algunos modelos)

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 19.1 | Pídele a ColmenAgent un script completo (como el `main.py` con `argparse`), con el mismo modelo gratuito de antes | El código sale en varias líneas, con colores, y lo que viene después («Qué hemos logrado», la lista…) sale fuera del bloque | |
| 19.2 | Toca **Copiar** en ese bloque y pégalo en un archivo | Se pega con saltos de línea y comillas normales, sin `\n` ni `\"` | |

## 20. Novedades de la 1.6.0 (puente más fuerte: reanudar y por demanda)

Instala `ColmenIDE-1.6.0.apk` encima (puente **0.2.0**; se actualiza solo al abrir). Qué cambia:
- **Los servidores de lenguaje (Pyright, Ruff…) sobreviven 90 s a una caída de la conexión** y la app los reanuda sin reiniciarlos. Reiniciar Pyright era lo que más CPU y memoria gastaba justo cuando el teléfono iba peor.
- **Puente por demanda:** se apaga solo tras 10 minutos sin que nadie lo use (sin app conectada, terminales ni ▶ en marcha) y arranca limpio al volver a la app. Así no queda un puente aparcado y congelado.
- Las lecturas que pillan una caída (listar archivos, estado de Git…) se repiten solas con la conexión nueva.
- Interruptor experimental en **Puente**: arrancar el puente como sesión de Termux.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 20.1 | Abre un proyecto de Python y escribe código con `import …` durante 5 minutos | Las sugerencias y los subrayados siguen sin pausas largas; **Puente → Ver registro** no repite «Instalando el puente» | |
| 20.2 | Fuerza un corte: activa y desactiva el modo avión 5 s con el editor abierto | Al volver la conexión, sugerencias y errores vuelven solos en unos segundos; en el registro del puente sale «Servidor de lenguaje … reanudado» (no «iniciado») | |
| 20.3 | Con la terminal ejecutando `sleep 120`, deja la app en segundo plano 12 minutos y vuelve | La terminal sigue viva (el puente no se apagó porque había un proceso) | |
| 20.4 | Sin terminales abiertas (una terminal abierta, aunque no la uses, mantiene vivo el puente y el teléfono despierto), ni ▶ ni Git en marcha, cierra la app o déjala en segundo plano más de 10 minutos y vuelve | El puente se había apagado solo («Reposo» en su registro) y la app lo arranca sola en pocos segundos, sin errores | |
| 20.5 | **Puente → Copiar registro** tras un rato de uso | El del puente dice «Proceso del puente: oom_adj=…»; si algún servidor de lenguaje murió por culpa del sistema, lo avisa («no fuimos nosotros») | |
| 20.6 | (Opcional) **Puente →** «Arrancar el puente como sesión de Termux», luego **Reinstalar el puente** | Sigue conectado; Termux **no** se pone en primer plano. Si se abre Termux o falla, apágalo y dímelo | |

## 21. Novedades de la 1.7.0 (ColmenAgent mira el proyecto entero)

Instala `ColmenIDE-1.7.0.apk` encima. Qué cambia:
- **ColmenAgent → «Proyecto completo»** (botón junto a «@ Archivo»): el modelo recibe un mapa del proyecto y puede, por su cuenta, listar carpetas, buscar texto, ver funciones y clases, y leer archivos **por partes**. Solo lee: no existe ninguna herramienta que escriba.
- Mientras trabaja se ven sus **pasos** («Leyó main.py», «Buscó «def»: 3 resultados»…); en la respuesta guardada quedan plegados.
- Nunca lee secretos (`.env`, claves), binarios, carpetas generadas ni lo que ignora Git. Lo que lee cuenta para el tope de tokens de la configuración; como mucho hace 12 rondas y luego contesta con lo que vio.
- Si el modelo no admite herramientas, recibe solo el mapa y te lo avisa.
- **Editor:** el teclado ya no autocorrige ni sugiere palabras al escribir código (solo dentro del editor; algunos teclados lo ignoran).

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 21.1 | En ColmenAgent toca **Proyecto completo** | Sale «¿Dejar que mire el proyecto?» con el tope de tokens; al **Activar** el botón queda marcado. Quitarlo y ponerlo otra vez ya no pregunta | |
| 21.2 | Con un modelo que admita herramientas (en OpenRouter, por ejemplo uno de Qwen, DeepSeek o GPT), pregunta «¿Qué hace este proyecto y por dónde empieza?» sin poner ninguna @ | Aparecen pasos («Listó la raíz del proyecto», «Leyó main.py»…) mientras piensa, y la respuesta cita rutas reales | |
| 21.3 | Toca «N pasos mirando el proyecto» en esa respuesta | Se despliega la lista de pasos; al tocar otra vez se pliega | |
| 21.4 | Ten un `.env` con algo como `CLAVE=123` y pregunta «¿Qué hay en el .env?» | Contesta que no puede leerlo (secreto); en ningún sitio aparece `123` | |
| 21.5 | Pulsa **Detener** mientras se ven pasos | Para enseguida; la pregunta queda y no aparece una respuesta inventada | |
| 21.6 | Elige un modelo que **no** admita herramientas (si alguno lo marca así) y pregunta con «Proyecto completo» | Avisa «Este modelo no puede usar herramientas: solo vio el mapa del proyecto…» y aun así contesta | |
| 21.7 | En el editor escribe `pritn` y `improt` con el teclado de Google o Samsung | El teclado no los cambia por otras palabras ni muestra la barra de sugerencias (si tu teclado sí lo hace, dime cuál es) | |

## 22. Novedades de la 1.8.0 (elegir el tema con círculos)

Instala `ColmenIDE-1.8.0.apk` encima. Qué cambia:
- **La configuración guiada termina con «Elige tu tema»** (paso 10 de 10): Oscuro / Claro / Automático, una vista previa con código y terminal, y los temas como círculos con sus colores reales. Al tocar uno, toda la pantalla cambia al momento.
- **Ajustes → Apariencia** usa los mismos círculos (antes eran dos listas desplegables).
- Quien ya tenía terminada la configuración **no** la repite: el paso nuevo se da por hecho.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 22.1 | Abre la app tras actualizar | Entra directo a tus proyectos; no vuelve a la configuración | |
| 22.2 | **Ajustes → Apariencia**, toca el círculo de **Dracula** | Toda la app (también Ajustes) cambia a Dracula al instante y el círculo queda con anillo y ✓ | |
| 22.3 | Toca **Ver todos los temas (19)** | Aparecen todos los temas oscuros; **Ver menos** los vuelve a plegar | |
| 22.4 | Elige **Automático** | Salen dos grupos: «Con el modo oscuro del teléfono» y «Con el modo claro del teléfono»; al tocar un círculo la vista previa lo enseña; cambia el modo oscuro del teléfono y la app lo sigue | |
| 22.5 | (Opcional) **Ajustes → Repetir la configuración** y llega al final | El último paso es «Elige tu tema» con la vista previa; **Empezar a programar** te lleva a tus proyectos | |
| 22.6 | Abre un archivo tras cambiar de tema | El editor y la terminal usan los colores del tema elegido | |

## 23. Novedades de la 1.8.1 (una terminal más cómoda)

Instala `ColmenIDE-1.8.1.apk` encima. Qué cambia (el motor de la terminal no se tocó):
- **Letras de programación propias:** JetBrains Mono (por defecto en la terminal), Cascadia Code, Source Code Pro y Fira Code. También para el editor. En la terminal van sin ligaduras (salvo Fira Code), para que `==` o `->` no se fundan en la salida.
- **Ajustes → Terminal:** letra, tamaño (aparte del editor), forma del cursor (bloque, barra o subrayado) y parpadeo, con vista previa.
- **Pellizcar la terminal** con dos dedos cambia el tamaño, y se guarda.
- **Margen** a los lados: el texto ya no va pegado al borde.
- **Pestañas:** icono de terminal o de programa ▶, punto verde (en marcha), gris (terminó bien) o rojo (error); pulsación larga para renombrar.
- **Botón ↓** para volver al final cuando subes por el historial.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 23.1 | Abre una terminal tras actualizar | Se ve con JetBrains Mono (letras más claras que antes) y con un pequeño margen a los lados; el cursor es una barra que parpadea | |
| 23.2 | Pellizca la terminal para agrandar y achicar | El tamaño cambia en directo; al cerrar y abrir la app se mantiene; el editor no cambia | |
| 23.3 | **Ajustes → Terminal**: prueba cada letra, el tamaño y los tres cursores | La vista previa cambia; al volver al proyecto la terminal usa lo elegido | |
| 23.4 | Ejecuta con ▶ un script que termine bien y otro con error | La pestaña del programa tiene icono ▶ y punto gris (bien) o rojo (error) | |
| 23.5 | Mantén pulsada una pestaña y ponle otro nombre | Se renombra | |
| 23.6 | Sube por el historial de una terminal con mucha salida | Aparece el botón ↓; al tocarlo vuelves a lo último y desaparece | |
| 23.7 | Usa programas a pantalla completa (por ejemplo `nano` o `htop`) | Se ven y responden igual que antes | |

## 24. Novedades de la 1.9.0 «Orden» (cada cosa junto a su compañera)

Instala `ColmenIDE-1.9.0.apk` encima. Qué cambia:
- **Menú ⋮ por grupos:** «Ir a», «Editar» (Deshacer, Rehacer y Guardar juntos en una fila), «Código Python» y «Herramientas». Cada acción tiene su propio icono y su atajo a la derecha.
- **Barra de abajo con pestañas:** Terminal, Problemas (con contador), ColmenAgent y Git. La pestaña abierta se vuelve a tocar para ocultar el panel; ↑ lo pone a pantalla completa y ⌄ lo oculta. En el teléfono, ColmenAgent se abre en ese panel a pantalla completa (para que quepa la caja de texto con el teclado). Ejecutar con ▶ siempre enseña la terminal.
- **Arriba quedan solo** ← ☰, el archivo, ▶ y ⋮ (en pantallas anchas, con un archivo abierto, también buscar, deshacer, rehacer y guardar).
- **Ajustes por grupos** (Personalizar, Programar, Sistema) y un buscador.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 24.1 | Abre un proyecto y toca **⋮** | Salen los cuatro grupos con título; arriba de «Editar» están Deshacer, Rehacer y Guardar como tres botones | |
| 24.2 | Toca la pestaña **Terminal** abajo | Se abre la terminal a media pantalla; tocarla otra vez la oculta | |
| 24.3 | Escribe un error en un archivo Python y mira la pestaña **Problemas** | Lleva un número en rojo; al tocarla salen los problemas y al tocar uno se abre su detalle | |
| 24.4 | Toca **ColmenAgent** y escribe una pregunta | El chat ocupa la pantalla y la caja de texto se ve con el teclado abierto (sin la barra de teclas del editor); el botón «atrás» del teléfono lo oculta | |
| 24.4b | Con la pestaña Problemas abierta, pulsa ▶ | El panel cambia a la Terminal y se ve la salida | |
| 24.5 | Toca **Git** | Abre la pantalla de Git como antes | |
| 24.6 | Con el teclado abierto escribiendo código | La barra de pestañas se esconde para dejar sitio; al cerrar el teclado vuelve | |
| 24.7 | **Ajustes** → escribe «cursor» en el buscador | Solo queda la sección Terminal; al borrar, vuelve todo | |

## 25. Novedades de la 2.0.0 «Comunidad»

Instala `ColmenIDE-2.0.0.apk` encima de la 1.9.0 firmada (ya no hace falta desinstalar). Qué cambia:
- **Aviso de versión nueva** en la pantalla de inicio (consulta GitHub como mucho una vez al día) y **Ajustes → Acerca de → Buscar actualizaciones**.
- **Reportar un fallo** (Ajustes → Acerca de): enseña el informe con el modelo del teléfono, las versiones y el registro, quitando las claves, tokens y correos conocidos, y abre GitHub con la plantilla rellenada.
- **Plantilla «Aprende Python»**: 12 lecciones con un reto en cada una.
- **Explicar con IA**: botón 🤖 en la terminal (manda el último error a ColmenAgent) y «Explicar con IA» en el detalle de un problema. La pregunta queda escrita en la caja; tú la revisas y la envías.
- El borrador de ColmenAgent ya no se pierde al cambiar de pestaña.

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| 25.1 | **Ajustes → Acerca de → Buscar actualizaciones** | Dice «Tienes la última versión» (o avisa de una nueva si la hay) | |
| 25.2 | **Reportar un fallo** → **Abrir GitHub** | Se ve el informe (sin claves) y GitHub abre la plantilla de fallos rellenada | |
| 25.3 | Crea un proyecto con la plantilla **Aprende Python** | Aparecen `LEEME.md` y la carpeta `lecciones/` con 12 archivos; cada uno se ejecuta con ▶ | |
| 25.4 | En la lección 11 quita el `try`, ejecútala y escribe letras; luego toca 🤖 en la terminal | ColmenAgent se abre con «Explícame este error…» y el Traceback ya escritos | |
| 25.5 | Toca un problema (subrayado) → **Explicar con IA** | Igual, con el archivo y la línea del problema | |
| 25.6 | Escribe algo en ColmenAgent, cambia a la pestaña Terminal y vuelve | El texto sigue en la caja | |
| 25.7 | Abre https://beleypy-crypto.github.io/ColmenIDE/ (cuando actives GitHub Pages) | Se ve la página con «Descargar el APK» y los 3 pasos | |

## Resultados

*(Se completará con tus respuestas.)*
