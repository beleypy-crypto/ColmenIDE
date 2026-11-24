# Prueba del puente en el Samsung Galaxy · ColmenIDE 0.1

Esta versión de ColmenIDE configura Termux, instala el puente y comprueba que
todo funciona. Todavía no tiene editor; eso llega en la siguiente versión.

Tardarás unos 15–25 minutos. La mayor parte es esperar a que se instalen
Python y Git.

## 1. Instalar ColmenIDE

1. Descarga `ColmenIDE-0.1.apk` en el teléfono. Si Chrome avisa de que "este tipo de archivo puede ser dañino", toca **Descargar de todos modos**.
2. Ábrelo desde **Mis archivos** → **Descargas**. Si no te deja instalarlo, desactiva un momento el **Bloqueador automático** (Ajustes → Seguridad y privacidad → Bloqueador automático) y vuelve a activarlo después.
3. Si pide permiso para "instalar apps desconocidas", actívalo para esa app y vuelve atrás.
4. Toca **Instalar**. Si Play Protect avisa, toca **Más detalles** → **Instalar de todos modos**.

ColmenIDE es una app distinta de "Prueba de editores"; las dos pueden estar instaladas a la vez.

## 2. Seguir la configuración guiada

Abre **ColmenIDE**. Te guiará en 8 pasos:

1. **Instalar Termux** desde F-Droid. La versión de Play Store no sirve. Si ya tienes Termux de Play Store, desinstálalo primero.
2. **Abrir Termux** una vez y esperar a que aparezca el `$`.
3. **Permitir apps externas**: copia el comando, pégalo en Termux y pulsa Enter.
4. **Dar permiso** a ColmenIDE para ejecutar comandos en Termux.
5. **Procesos secundarios**: el interruptor de Opciones de desarrollador.
6. **Batería**: permitir ColmenIDE y poner Termux "Sin restricciones".
7. **Instalar Python y Git**. Necesita internet y tarda varios minutos. Termux puede mostrar una notificación de "tarea" mientras tanto.
8. **Instalar el puente**. ColmenIDE lo instala y lo arranca sola.

Al terminar aparece la pantalla **Puente**.

Notas:
- Si te equivocas en un paso, usa **Volver al paso anterior**. Si Termux rechaza una orden, ColmenIDE te devuelve sola al paso del comando.
- Si en el paso 4 no aparece la ventana del permiso, y en Ajustes → Aplicaciones → ColmenIDE → Permisos no está "Ejecutar comandos en el entorno de Termux", desinstala ColmenIDE y vuelve a instalarla (con Termux ya instalado).
- Cuando el puente está en marcha, Termux muestra una notificación con "1 tarea". Es normal: es el puente.

## 3. Pulsar «Probar»

En la pantalla Puente, el punto de arriba debe estar **verde** ("Conectado").
Pulsa **Probar** y anota el resultado de cada paso:

| # | Paso | ✅ / ❌ | Qué dice |
|---|------|:------:|----------|
| 1 | Conexión y versión | | |
| 2 | Crear proyecto de prueba | | |
| 3 | Guardar y leer un archivo | | |
| 4 | Ejecutar Python | | |
| 5 | Git | | |
| 6 | Lenguajes (solo información) | ℹ️ | |

## 4. Pruebas de resistencia

| # | Qué hacer | Qué debe pasar | ✅ / ❌ |
|---|-----------|----------------|:------:|
| A | Cierra ColmenIDE (desliza la app fuera de Recientes) y vuelve a abrirla | Se conecta sola en unos segundos; Probar vuelve a salir bien | |
| B | Bloquea el teléfono 5 minutos y desbloquéalo | Si dice "Se perdió la conexión", Reconectar la recupera; Probar sale bien | |
| C | Cierra Termux desde Recientes y pulsa **Reconectar** en ColmenIDE | Vuelve a arrancar el puente y se conecta | |
| D | Reinicia el teléfono, abre ColmenIDE | Se conecta sola (puede tardar unos segundos más) | |

## 5. Si algo falla

Pulsa **Copiar registro** en la pantalla Puente y pega el texto en el chat. Ahí
está todo lo que hizo la app y lo que dijo el puente.

Si te quedas atascado en un paso de la configuración, haz también una captura
de pantalla.

## Resultados

**2026-11-24 · Galaxy Tab A9+ (SM-X210), Android 16, Termux 0.119.0-beta.3 (F-Droid)**

- **ColmenIDE 0.1** se quedaba en el paso 7: Termux decía «Mandatory extra missing
  to RunCommandService: com.termux.RUN_COMMAND_PATH». La app escribía los extras
  con punto (`com.termux.RUN_COMMAND.PATH`) y Termux los ignoraba todos.
  Corregido en **0.1.1**, con una prueba que fija los nombres exactos.
- **Configuración guiada (0.1.1):** los 8 pasos sin problemas. Actualizar
  Termux e instalar Python y Git tardó 71 s.
- **Probar:** 5 pasos OK y Lenguajes como información. Puente 0.1.0,
  Python 3.14.10, git 2.56.1; tildes y emoji bien en archivos y en la salida.
- **Lenguajes:** solo Python está completo. C++ sale como no instalado aunque
  clang ya está, porque el lenguaje también necesita cmake y make.
- **Pruebas de resistencia A–D:** pendientes.
