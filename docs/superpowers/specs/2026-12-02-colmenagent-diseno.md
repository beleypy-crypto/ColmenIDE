# ColmenAgent — asistente de IA de solo lectura (diseño, borrador)

Estado: **idea para aprobar**. No hay código todavía. Mockups: `docs/diseno/colmenagent/chat.png` y `docs/diseno/colmenagent/modelos-sesiones-memoria.png` (los nombres de modelos son ejemplos).

## 1. Qué es y qué no es
Un chat dentro de ColmenIDE que **lee** los archivos del proyecto y responde dudas: errores, posibles bugs, mejoras, cómo está organizado el código.
**No edita nada.** No existen herramientas de escritura: no es que el agente "prometa" no tocar el proyecto, es que no puede. El código que sugiera se copia a mano.

## 2. Proveedores y modelos
- Una capa «compatible con OpenAI» (URL base + clave) cubre OpenAI, NVIDIA NIM, OpenRouter, Groq, DeepSeek, Ollama o LM Studio en red local y «Otro (URL)». Las URL exactas de cada proveedor se verifican al implementarlo.
- Anthropic usa otro formato; va como segundo adaptador (fase 5).
- **Modelos:** se piden a `GET {url}/models` y se elige con un toque. OpenRouter da metadatos (contexto, parámetros admitidos); OpenAI y NVIDIA solo dan el id, así que las etiquetas («razonamiento», «herramientas») son una estimación editable.
- **Esfuerzo:** `reasoning_effort` (OpenAI), `reasoning.effort` (OpenRouter), `thinking.budget_tokens` (Anthropic). Si el modelo no lo admite, el control se oculta. Cada sesión recuerda su modelo y esfuerzo.

## 3. Qué archivos lee (selección inteligente)
| Modo | Cómo se activa | Qué hace |
|---|---|---|
| Archivo | `@ruta` | Adjunta ese archivo (con tope de tamaño; si es muy grande, lo resume por partes). |
| Carpeta | `@carpeta/` | La lista y la IA lee archivo por archivo lo que haga falta. |
| Seleccionado | botón | Lo que tengas abierto o seleccionado en el editor. |
| Proyecto completo | interruptor | Modo agente de **solo lectura**: recibe un mapa del proyecto (árbol, tamaños, README, `pyproject`, funciones principales) y decide qué leer con `listar_carpeta`, `leer_archivo(rango)`, `buscar_texto` y `simbolos`. Los pasos se ven («Leyó 5 archivos»). |

- **`@`:** al escribirlo sale un autocompletado por término (el mismo buscador difuso de «Abrir archivo por nombre»); la mención queda **azul** como chip.
- **Siempre excluidos:** `.env`, claves y certificados (`*.pem`, `id_rsa`…), binarios, lo que esté en `.gitignore`, `.venv`, `node_modules`. Solo entran si lo pides tú explícitamente.
- **Límites por consulta:** máximo de archivos, tokens y pasos. Antes de enviar, si pasa de un umbral, muestra «se enviarán N archivos (~X tokens)» y pide confirmar.
- Si el modelo no admite herramientas, «Proyecto completo» pasa a un modo sin agente: mapa + archivos que tú elijas.

## 4. Memoria
- **Por sesión:** historial propio y un **resumen móvil**: al llegar al ~70 % del contexto del modelo se resume lo antiguo y se conserva lo importante. Las sesiones no se mezclan.
- **Por proyecto:** «notas del proyecto» (arquitectura, convenciones, carpetas que no se revisan, pendientes). El agente propone notas tras cada intercambio (con confirmación) y tú puedes escribir, editar o borrar. Una opción permite que una sesión no use las notas.
- Se guarda **solo en el teléfono** (almacenamiento privado de la app), no en la carpeta del proyecto ni en Git.

## 5. Interfaz
- Tableta: panel a la derecha del editor (como la barra secundaria de VS Code). Teléfono: pantalla completa.
- Cabecera: sesión, «＋ Nueva», memoria; modelo y esfuerzo con un toque; medidor de contexto.
- Respuestas en **Markdown**: títulos, listas, tablas, citas, enlaces, código en línea y **bloques de código con los mismos colores del editor** (motor TextMate y tema activo) y botón **Copiar**. Respuesta en streaming con botón de parar. Acciones: copiar respuesta, regenerar, «recordar en la memoria».

## 6. Seguridad y privacidad
- La clave se cifra con Android Keystore (el mismo mecanismo del token de Git); nunca va a registros, informes ni a Git.
- Los archivos salen del teléfono hacia el proveedor que elijas: se avisa la primera vez y se explica en Ajustes.
- Sin telemetría. Contador de tokens por sesión y estimación de coste si el proveedor da precios.

## 7. Fases (cada una se entrega y se prueba sola)
1. **Núcleo:** conexión, chat con streaming, lista de modelos, Markdown con código resaltado y copiar. Sesiones guardadas.
2. **Archivos:** `@` con autocompletado y chips azules, carpetas, «Seleccionado», exclusiones y confirmación antes de enviar.
3. **Agente de lectura:** «Proyecto completo» con herramientas de solo lectura, límites y pasos visibles.
4. **Memoria:** resumen móvil por sesión y notas por proyecto editables.
5. **Pulido:** esfuerzo por modelo, estimación de coste, Anthropic nativo.

## 8. Riesgos
- Cada proveedor «compatible» tiene diferencias; hay que probar con cada uno y tener un modo de compatibilidad.
- Las herramientas (function calling) no las admiten todos los modelos.
- «Proyecto completo» puede gastar muchos tokens: por eso los límites y la confirmación.
- Librería de Markdown: solo licencias permisivas (p. ej. CommonMark, BSD-2). Nada GPL.
- Lo que se envía a terceros es lo más delicado: las exclusiones por defecto no se pueden desactivar sin un gesto explícito.

## 9. Por decidir
1. ¿Panel lateral en tableta y pantalla completa en teléfono?
2. ¿Las notas del proyecto las propone la IA con confirmación, o solo las escribes tú?
3. ¿Qué proveedores primero? (propuesta: OpenRouter, NVIDIA NIM y OpenAI.)
4. ¿Quieres un tope de coste/tokens por consulta configurable?
