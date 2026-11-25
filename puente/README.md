# puente

Programa en Python (solo biblioteca estándar, Python 3.11+) que corre dentro de
Termux y da a la app IDE de Android acceso a archivos, terminales, Git y
paquetes mediante un WebSocket local protegido con token.

- Escucha solo en `127.0.0.1` (puerto por defecto `48765`).
- Cada conexión debe enviar `Authorization: Bearer <token>`.
- Todas las rutas del protocolo son relativas a la raíz de proyectos.

## Empaquetado

```bash
python tools/empaquetar.py            # genera dist/puente.pyz (< 200 KiB)
python tools/empaquetar.py --salida /otra/ruta/puente.pyz
```

## Ejecución en Termux

```bash
mkdir -p ~/.puente && cp puente.pyz ~/.puente/
python3 ~/.puente/puente.pyz --token-archivo ~/.puente/token
```

Opciones: `--puerto` (48765; `0` elige uno libre), `--raiz` (`~/proyectos`),
`--dir-estado` (`~/.puente`), `--version`. Al arrancar imprime
`puente 0.1.0 escuchando en 127.0.0.1:<puerto>`. `SIGTERM`/`SIGINT` lo detienen
limpiamente (código 0).

### Registro y parada

- El registro va a `stderr` (INFO, con fecha y hora): arranque, conexiones
  aceptadas, handshakes rechazados (401/400) y desconexiones. Nunca incluye el
  token, cabeceras ni credenciales.
- Una vez escuchando escribe su pid (modo `0600`) en `<dir-estado>/puente.pid`
  y lo borra al salir limpiamente (`SIGTERM`/`SIGINT`); no lo borra si contiene
  otro pid. Para actualizar: `kill "$(cat ~/.puente/puente.pid)"`.

### Archivo de token

Debe ser un archivo regular, no vacío, con permisos `0600` (sin acceso para
grupo ni otros): `chmod 600 ~/.puente/token`. Se usa su contenido sin espacios
laterales.

### Códigos de salida

| Código | Significado |
|---|---|
| 0 | Parada limpia |
| 1 | Error al iniciar el servidor |
| 2 | Argumentos inválidos (p. ej. puerto fuera de 0–65535) |
| 3 | Puerto en uso |
| 4 | Archivo de token ilegible, vacío o con permisos inseguros |

## Protocolo

- Petición: `{"id": 1, "metodo": "archivos.leer", "params": {"ruta": "a.txt"}}`
- Respuesta: `{"id": 1, "resultado": {...}}` o
  `{"id": 1, "error": {"codigo": "NO_EXISTE", "mensaje": "..."}}`
- Evento (sin `id`): `{"evento": "sesion.salida", "params": {...}}`
- `modificado` es siempre `st_mtime_ns` (entero). `""` es la raíz.
- Códigos de error: `MENSAJE_INVALIDO`, `METODO_DESCONOCIDO`, `PARAMS_INVALIDOS`,
  `RUTA_INVALIDA`, `NO_EXISTE`, `YA_EXISTE`, `ES_CARPETA`, `NO_ES_CARPETA`,
  `CONFLICTO`, `ARCHIVO_DEMASIADO_GRANDE`, `SESION_NO_EXISTE`,
  `DEMASIADAS_SESIONES`, `NO_ES_REPO`, `SIN_IDENTIDAD`, `GIT_ERROR`,
  `LENGUAJE_DESCONOCIDO`, `REQUERIDO_POR_PUENTE`, `INTERNO`.

### Métodos

| Método | Parámetros | Resultado |
|---|---|---|
| `puente.info` | – | `version`, `protocolo`, `raiz`, `python`, `termux` |
| `archivos.listar` | `ruta` | entradas de la carpeta |
| `archivos.leer` | `ruta` | contenido y `modificado` |
| `archivos.escribir` | `ruta`, `contenido`, `codificacion` (`utf-8`\|`base64`), `modificado_esperado?` | `modificado`; `CONFLICTO` si cambió |
| `archivos.crear` | `ruta`, `tipo` (`archivo`\|`carpeta`) | – |
| `archivos.renombrar` | `desde`, `hasta` | – |
| `archivos.borrar` | `ruta` | – |
| `archivos.vigilar` | `ruta`, `intervalo?` (s) | `vigilancia_id` |
| `archivos.dejar_de_vigilar` | `vigilancia_id` | – |
| `sesiones.abrir` | `tipo` (`terminal`\|`proceso`), `comando?` (obligatorio en `proceso`), `cwd?`, `columnas?`, `filas?`, `activar_venv?` (terminal: si existe `.venv/bin/activate` en `cwd`, escribe `source .venv/bin/activate`) | `sesion_id` |
| `sesiones.adjuntar` | `sesion_id` | `historial_b64`, `viva`, `codigo_salida`, `urls` |
| `sesiones.escribir` | `sesion_id`, `datos_b64` | – |
| `sesiones.redimensionar` | `sesion_id`, `columnas`, `filas` | – |
| `sesiones.senal` | `sesion_id`, `senal` (`INT`\|`TERM`\|`KILL`) | – |
| `sesiones.cerrar` | `sesion_id` | – |
| `sesiones.listar` | – | `sesiones` (`sesion_id`, `tipo`, `comando`, `cwd`, `viva`, `codigo_salida`, `creada`, `urls`) |
| `git.estado` | `repo` | estado del repositorio (`rama`, `commit`, `upstream`, `adelante`, `atras`, `cambios`, `fusion_en_curso`, `origen`) |
| `git.diff` | `repo`, `ruta`, `preparado?` | diferencia |
| `git.preparar` / `git.quitar` | `repo`, `rutas` | – |
| `git.commit` | `repo`, `mensaje` | `hash`; `SIN_IDENTIDAD` si falta identidad |
| `git.configurar_identidad` | `nombre`, `correo` | – (configuración global) |
| `git.ramas` | `repo` | `ramas` (`nombre`, `actual`) |
| `git.cambiar_rama` | `repo`, `nombre`, `crear?` | – |
| `git.iniciar` | `repo` | – (crea la carpeta si falta; rama `main`) |
| `git.clonar` | `url`, `destino`, `credenciales?` (`{usuario, token}`) | `sesion_id` (proceso) |
| `git.push` / `git.pull` | `repo`, `credenciales?` (`{usuario, token}`) | `sesion_id` (proceso) |
| `paquetes.catalogo` | – | `lenguajes` (`instalado`, `version`, `tamano_kib`, …): `python` (python, uv), `javascript` (nodejs-lts, npm), `java`, `cpp`, `rust` y `ayuda-python` (ruff, nodejs-lts, npm + `npm install -g pyright`) |
| `paquetes.instalar` / `paquetes.quitar` | `lenguaje` | `sesion_id` (proceso); quitar Python da `REQUERIDO_POR_PUENTE`; quitar `ayuda-python` quita pyright y ruff, no Node |
| `lsp.iniciar` | `servidor` (`pyright`\|`ruff`), `proyecto` | `lsp_id`, `ruta` (carpeta absoluta del proyecto); `NO_INSTALADO` si falta la ayuda para Python |
| `lsp.enviar` | `lsp_id`, `mensaje` (objeto JSON-RPC; se escribe en el orden recibido) | – |
| `lsp.detener` | `lsp_id` | – |

Notas de comportamiento:

- Los comandos Git que modifican (`add`, `restore`, `rm`, `commit`, `config`,
  `switch`, `init`) no se matan al desconectarse el cliente: terminan solos
  (un commit tiene hasta 10 min por los hooks). Al agotarse el tiempo o al
  parar el puente reciben `SIGTERM` (git borra sus candados) y `SIGKILL` solo
  tras 5 s. Los de lectura usan `GIT_OPTIONAL_LOCKS=0` y se matan al cancelar.
- Con `credenciales`, git se ejecuta con `-c credential.helper=` para que
  ningún helper (p. ej. `store`) escriba el token en disco.
- Errores del sistema al escribir: sin espacio, sin permiso o ruta de solo
  lectura llegan con código `INTERNO` y un mensaje en español.
- `archivos.cambio` no informa de los temporales `.puente-*.tmp` del propio puente.
- Un servidor LSP pertenece a la conexión que lo arrancó: al cerrarse esta se
  mata (máximo 6 vivos). Pyright se lanza con `node …/pyright/langserver.index.js --stdio`.
- `pkg` se ejecuta con `-y` y `--force-confdef --force-confold` (sin preguntas de dpkg).
- Toda sesión lleva `UV_PYTHON_DOWNLOADS=never` y `UV_PYTHON_PREFERENCE=only-system`
  (salvo que ya existan): en Android uv solo puede usar el Python de Termux.

### Eventos

| Evento | Parámetros |
|---|---|
| `archivos.cambio` | `vigilancia_id`, `rutas`, `truncado` |
| `sesion.salida` | `sesion_id`, `datos_b64` |
| `sesion.terminada` | `sesion_id`, `codigo_salida` |
| `sesion.url` | `sesion_id`, `url` (una vez por URL distinta) |
| `sesion.desincronizada` | `sesion_id` (se descartó salida; volver a llamar a `sesiones.adjuntar`) |
| `lsp.mensaje` | `lsp_id`, `mensaje` (cada mensaje JSON-RPC del servidor) |
| `lsp.terminado` | `lsp_id`, `codigo` |

## Pruebas

```bash
cd puente
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]' && .venv/bin/pytest
```

Incluye una prueba de punta a punta que empaqueta `puente.pyz` y lo ejecuta
como proceso aparte.
