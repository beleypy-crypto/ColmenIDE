# Prueba de editores en el Samsung Galaxy

Esta prueba decide qué editor usará la app. Son tres candidatos:

1. **Sora**: nativo de Android.
2. **CodeMirror 6**: web, pensado para móviles.
3. **Monaco**: el editor de VS Code.

Tardarás unos 20–30 minutos.

## 1. Instalar la app de prueba

1. Descarga `prueba-editores-debug.apk` en el teléfono.
2. Ábrelo desde **Mis archivos** → **Descargas**.
3. Si aparece "Por tu seguridad, tu teléfono no puede instalar apps desconocidas", toca **Ajustes**, activa **Permitir desde esta fuente** y vuelve atrás.
4. Toca **Instalar**. Si Play Protect avisa de que la app es desconocida, toca **Más detalles** → **Instalar de todos modos**. Es normal en una app que no viene de Play Store.
5. Abre **Prueba de editores**.

## 2. Cómo usarla

- En la pantalla de inicio eliges el **lenguaje**, activas o desactivas **Archivo grande (5 000 líneas)** y tocas el editor que quieres probar.
- Para volver al inicio, usa el gesto o el botón **Atrás**.
- Debajo del editor está la **barra de teclas**: Tab, flechas, `{ } ( ) ;` y otras teclas, y **Deshacer**. Si no ves todas las teclas, deslízala hacia los lados.
- **Cambiar de teclado:** haz cada punto primero con el **Teclado Samsung**. Si tienes Gboard, repítelo con Gboard. Para cambiar, ve a Ajustes → Administración general → Lista de teclados y predeterminado → Teclado predeterminado.

## 3. Comprobaciones

Usa Python salvo que el punto diga otro lenguaje. Marca ✅ si sale bien y ❌ si sale mal. Si no tienes Gboard, deja esa columna vacía.

| # | Qué hacer | Qué debe pasar | Sora · Samsung | Sora · Gboard | CodeMirror · Samsung | CodeMirror · Gboard | Monaco · Samsung | Monaco · Gboard |
|---|-----------|----------------|:-:|:-:|:-:|:-:|:-:|:-:|
| 1 | Al final del archivo, escribe `def suma(a, b):` y pulsa Enter | La línea nueva queda con sangría. Ninguna letra duplicada ni perdida | | | | | | |
| 2 | Escribe `canción ñandú` | Las tildes y la ñ salen bien a la primera | | | | | | |
| 3 | Escribe `hol` y toca una sugerencia de la barra de predicción del teclado | Reemplaza la palabra correcta, sin duplicar | | | | | | |
| 4 | Mantén pulsado borrar 3 segundos | Borra seguido, sin saltos ni bloqueos | | | | | | |
| 5 | Doble toque en una palabra, arrastra las asas, copia 20 líneas y pégalas | Selecciona lo esperado. Copiar y pegar funciona | | | | | | |
| 6 | Activa "Archivo grande", abre el editor, desplázate hasta el final y escribe | Sin retraso apreciable al desplazarte ni al escribir | | | | | | |
| 7 | Barra de teclas: Tab, ←, →, `{` y Deshacer | Cada tecla hace lo que dice | | | | | | |
| 8 | Con texto escrito, gira el teléfono | No se pierde el texto | | | | | | |
| 9 | En **JavaScript**, escribe `function f() {` y pulsa Enter | Queda con sangría y el `}` correcto | | | | | | |
| 10 | Activa el **modo avión** y abre cada editor | Carga con colores, sin internet | | | | | | |

## 4. Tu opinión

| Editor | Comodidad (1 = incómodo, 5 = muy cómodo) | Comentarios |
|--------|:-:|-------------|
| Sora | | |
| CodeMirror 6 | | |
| Monaco | | |

## 5. Cómo se decide

1. Gana el **primero de esta lista que pase los 10 puntos con los dos teclados**: Sora, luego CodeMirror y luego Monaco.
2. Si ninguno los pasa todos, gana el que pase **más puntos con el Teclado Samsung**.
3. Si hay empate, gana el que tenga **más comodidad**.

Cuando termines, envía la tabla con los ✅/❌, tus notas y tus comentarios. Una foto o el texto copiado sirven.

## Resultados

*(Se completará con tus respuestas.)*
