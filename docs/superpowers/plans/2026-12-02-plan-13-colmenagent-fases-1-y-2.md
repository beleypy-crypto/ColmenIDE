# Plan 13 — ColmenAgent, fases 1 y 2 (ColmenIDE 1.5.0)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline).

**Goal:** Chat de IA de solo lectura dentro de la app: conexión con OpenAI/NVIDIA/OpenRouter/URL propia, modelos leídos de la API, respuestas en Markdown con código resaltado y copiable, sesiones guardadas por proyecto (fase 1) y `@archivo`/`@carpeta/` con autocompletado y chips azules, «Seleccionado», exclusiones de seguridad y confirmación de envío (fase 2).

**Architecture:** Paquete `dev.colmenide.app.agente`. Núcleo sin Android (probado en JVM): `ClienteIAHttp` (OkHttp + SSE), `RepositorioSesiones` (JSON en el almacenamiento privado), menciones, exclusiones y armado de contexto. La interfaz son composables nuevos (`PanelAgente`, `MarkdownVista`, diálogo de conexión) y un `AgenteViewModel`. La clave se cifra con Keystore (como el token de Git). El agente no tiene ninguna herramienta de escritura.

**Spec:** `docs/superpowers/specs/2026-12-02-colmenagent-diseno.md` y mockups `docs/diseno/colmenagent/*.png` (aprobados por el dueño: panel lateral en tableta y pantalla completa en teléfono; notas con confirmación (fase 4); proveedores OpenRouter, NVIDIA NIM y OpenAI primero; tope de tokens por consulta configurable).

## Global Constraints
- Rama `ccr-0d27c8dc-0zlqc7`; sin PR; sin identificadores de modelo en commits; español sencillo; sin GPL (CommonMark es BSD-2).
- Versión `1.5.0` (versionCode 12). El puente no cambia.
- Clave de API: solo cifrada (Keystore), nunca en registros, informes, mensajes de error ni Git. Los errores de red no incluyen cabeceras.
- Exclusiones por defecto al adjuntar: `.env*`, claves/certificados (`*.pem`, `*.key`, `id_rsa*`, `*.p12`, `*.jks`, `*.keystore`, `credentials*`, `secrets*`), binarios, lo de `.gitignore`, `.git`, `node_modules`, `.venv`, `__pycache__`, `build`, `target`, `.gradle`. Un archivo secreto mencionado a mano solo se envía tras confirmar.
- Límites por consulta (ajustables): 40 000 tokens, 30 archivos, 60 KB por archivo; confirmación si >3 archivos, >8 000 tokens o hay secretos.
- Tokens estimados = caracteres / 4. Las URL base: OpenAI `https://api.openai.com/v1`, NVIDIA `https://integrate.api.nvidia.com/v1`, OpenRouter `https://openrouter.ai/api/v1` (no se pudieron comprobar en vivo desde el entorno de desarrollo).

## Review Focus
1. La clave no aparece en ningún texto de error, informe ni registro; solo viaja en la cabecera `Authorization` al `urlBase` del proveedor elegido.
2. Cancelar a mitad de una respuesta: no queda la conexión abierta ni se pierde lo ya recibido; guardar sesión no corrompe el archivo.
3. `@` con carpetas enormes, secretos, binarios y rutas con `..`: nunca se lee fuera del proyecto ni se envía lo excluido.
4. Markdown mal formado o a medias (streaming): no se cuelga ni rompe la pantalla.
5. Un proveedor que devuelve lista de modelos rara, vacía o con errores: mensaje claro, sin caída.

### Task 1: Red — `Proveedores.kt`, `ClienteIA.kt`
Produce `Proveedor`, `PROVEEDORES`, `ModeloIA`, `MensajeIA`, `Esfuerzo`, `EventoIA`, `ErrorIA`, `interface ClienteIA { suspend fun modelos(): List<ModeloIA>; fun conversar(modelo, mensajes, esfuerzo): Flow<EventoIA> }`, `ClienteIAHttp`.

### Task 2: Claves y ajustes — `AlmacenClavesIA.kt`, `AjustesIA.kt`

### Task 3: Sesiones — `Sesiones.kt` (`SesionChat`, `RepositorioSesiones`)

### Task 4: Markdown y código — `Markdown.kt` (AST), `ResaltadorCodigo.kt`, `MarkdownVista.kt`

### Task 5: Menciones y contexto — `Menciones.kt`, `Exclusiones.kt`, `Contexto.kt`

### Task 6: `AgenteViewModel.kt`

### Task 7: Interfaz — `PanelAgente.kt`, `DialogoConfigurarAgente.kt`, integración en `PantallaEspacio`/`MainActivity`/Ajustes

### Task 8: Entrega 1.5.0 (lista de prueba sección 14, suites, APK, revisión final)
