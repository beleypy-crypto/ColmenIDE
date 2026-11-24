# Plan 2: Puente — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Construir el puente que corre dentro de Termux y le da a la app
acceso a archivos, terminales y procesos, Git y paquetes de lenguajes, por un
WebSocket local protegido con token, empaquetado como un solo archivo
`puente.pyz`.

**Architecture:** Programa Python que **solo usa la biblioteca estándar en
tiempo de ejecución** (Termux siempre tiene Python, porque el diseño lo
instala como base). Un servidor asyncio escucha en `127.0.0.1`, acepta
WebSocket con un servidor RFC 6455 propio y exige un token en la cabecera. Los
mensajes son JSON con un `metodo` por espacio de nombres (`archivos.*`,
`sesiones.*`, `git.*`, `paquetes.*`), y en el futuro `lsp.*`. Las terminales y
procesos son sesiones PTY que pertenecen al puente, no a la conexión, así que
sobreviven aunque la app se cierre. Git clonar/push/pull y la instalación de
paquetes se ejecutan como sesiones de proceso, para que su progreso se vea en
vivo. Se empaqueta con `zipapp` en `puente.pyz`, lo bastante pequeño para que
la app lo instale en Termux mediante `RUN_COMMAND` (plan 3).

*Decisión del constructor (§8 del diseño):* el puente se escribe en **Python**
y no en Go o Node.js, porque Python ya está en Termux, el puente queda en un
archivo de texto pequeño que la app puede instalar y actualizar sin descargas,
y tiene PTY real en la biblioteca estándar (`pty`, `termios`, `fcntl`).

**Tech Stack:** Python ≥ 3.11 (solo biblioteca estándar en tiempo de
ejecución). Desarrollo y pruebas: `pytest==9.2.0`, `pytest-asyncio==1.5.0`,
`websockets==17.4` (como **cliente** independiente en las pruebas, para
comprobar que el servidor WebSocket propio cumple el estándar). Git 2.43+.

**Spec:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`
(§3 restricciones, §6.3 puente, §6.5 paquetes, §7 seguridad).

## Global Constraints

- Escucha **solo en `127.0.0.1`**. Toda conexión exige `Authorization: Bearer <token>`, comparado con `hmac.compare_digest`.
- Sin dependencias fuera de la biblioteca estándar en `puente/src/`.
- Raíz de proyectos por defecto: `~/proyectos`. Ninguna operación de archivos sale de la raíz.
- Terminales y procesos **siguen vivos aunque se cierre la app**; al reconectar, la app se reengancha y recibe lo ocurrido.
- Mientras haya procesos vivos se mantiene `termux-wake-lock`; al no quedar ninguno, `termux-wake-unlock`.
- El protocolo debe permitir añadir un espacio de nombres `lsp.*` sin cambiar lo demás.
- El puente está versionado: `VERSION = "0.1.0"`, `VERSION_PROTOCOLO = 1`.
- Paquetes de Termux por lenguaje: Python `python`; JavaScript `nodejs-lts`; Java `openjdk-21`, `maven`, `gradle`; C++ `clang`, `cmake`, `make`; Rust `rust`. Siempre: `git` y `python`.
- Credenciales Git: nunca se escriben en disco ni aparecen en listados o registros.
- Textos de error para el usuario en español.

## Review Focus

1. **Rutas con espacios, tildes y emoji** (`mi proyecto/ñandú 😀.py`): todo funciona en UTF-8 de punta a punta. Prueba `test_ruta_con_tildes_y_espacios` (Tarea 3) y `test_cwd_con_tildes` (Tarea 5).
2. **Archivo cambiado fuera del editor** (un `git pull`, un formateador): guardar no debe pisarlo en silencio. Prueba `test_escribir_con_modificado_viejo_da_conflicto` (Tarea 3).
3. **La app muere a mitad de un proceso**: el proceso sigue y al volver se ve su salida. Prueba `test_sesion_sobrevive_a_la_desconexion` (Tarea 5).
4. **Salida enorme o sin fin** (`npm install`, un bucle que imprime sin parar): la memoria del puente queda acotada y un cliente lento no lo bloquea. Pruebas `test_historial_acotado` y `test_cliente_lento_recibe_desincronizada` (Tarea 5).
5. **Enlace simbólico que apunta fuera de la raíz**: se puede ver en la lista, pero no leer ni escribir a través de él. Prueba `test_enlace_que_sale_de_la_raiz` (Tarea 3).

## Estructura de archivos

```
puente/
  pyproject.toml            proyecto sin dependencias; extras dev; config de pytest
  src/puente/
    __init__.py             VERSION, VERSION_PROTOCOLO
    __main__.py             línea de comandos y arranque
    ws.py                   servidor WebSocket mínimo (RFC 6455)
    protocolo.py            ErrorPuente, Enrutador, formato de mensajes
    servidor.py             Config, Servidor, Conexion (autenticación, eventos, wake lock)
    rutas.py                confinamiento de rutas dentro de la raíz
    archivos.py             archivos.*
    vigilante.py            archivos.vigilar (sondeo)
    sesiones.py             sesiones.* (PTY, historial, URLs)
    git.py                  git.*
    paquetes.py             paquetes.*
  tools/empaquetar.py       genera dist/puente.pyz
  tests/
    conftest.py             fixtures: puente en marcha + cliente
    test_*.py
```

## Protocolo (referencia para todas las tareas)

- Petición: `{"id": <int>, "metodo": "<espacio>.<accion>", "params": {…}}`
- Respuesta: `{"id": <int>, "resultado": {…}}` o `{"id": <int>, "error": {"codigo": "<CODIGO>", "mensaje": "<texto en español>"}}`
- Evento: `{"evento": "<nombre>", "params": {…}}` (sin `id`)
- Códigos de error: `MENSAJE_INVALIDO`, `METODO_DESCONOCIDO`, `PARAMS_INVALIDOS`, `RUTA_INVALIDA`, `NO_EXISTE`, `YA_EXISTE`, `ES_CARPETA`, `NO_ES_CARPETA`, `CONFLICTO`, `ARCHIVO_DEMASIADO_GRANDE`, `SESION_NO_EXISTE`, `DEMASIADAS_SESIONES`, `NO_ES_REPO`, `SIN_IDENTIDAD`, `GIT_ERROR`, `LENGUAJE_DESCONOCIDO`, `REQUERIDO_POR_PUENTE`, `INTERNO`.
- Las rutas que viajan en el protocolo son **relativas a la raíz**, con `/`; `""` es la raíz.
- `modificado` siempre es `st_mtime_ns` (entero).

---

### Task 1: Servidor WebSocket mínimo

**Files:**
- Create: `puente/pyproject.toml`, `puente/src/puente/__init__.py`, `puente/src/puente/ws.py`
- Test: `puente/tests/test_ws.py`

**Interfaces:**
- Produces (`puente.ws`):
  - `async def aceptar(lector: asyncio.StreamReader, escritor: asyncio.StreamWriter, autorizar: Callable[[dict[str, str]], bool], max_mensaje: int = 16 * 1024 * 1024) -> ConexionWS | None`: lee la petición HTTP, responde `400` si no es una actualización WebSocket válida (GET, `Upgrade: websocket`, `Sec-WebSocket-Version: 13`, clave presente) y `401` si `autorizar(cabeceras_en_minusculas)` es falso; en ambos casos cierra y devuelve `None`.
  - `class ConexionWS`: `async def recibir(self) -> str | None` (mensaje de texto completo, reensamblando fragmentos; contesta pings con pong; `None` al cerrarse), `async def enviar(self, texto: str) -> None`, `async def cerrar(self, codigo: int = 1000) -> None`, `cerrada: bool`.
  - Cierres: binario → 1003; mayor que `max_mensaje` → 1009; trama del cliente sin máscara → 1002.

- [ ] **Step 1: `pyproject.toml`**

`requires-python = ">=3.11"`, `dependencies = []`, extra `dev = ["pytest==9.2.0", "pytest-asyncio==1.5.0", "websockets==17.4"]`,
`[tool.pytest.ini_options]` con `asyncio_mode = "auto"`, `testpaths = ["tests"]`, `pythonpath = ["src"]`.
`__init__.py`: `VERSION = "0.1.0"`, `VERSION_PROTOCOLO = 1`.

- [ ] **Step 2: Escribir las pruebas que fallan**

Cada prueba arranca un `asyncio.start_server` en `127.0.0.1:0` cuyo manejador
llama a `aceptar(..., autorizar=lambda c: c.get("authorization") == "Bearer t")`
y devuelve en eco lo que recibe; el cliente es `websockets.asyncio.client.connect`.

```python
async def test_rechaza_sin_token(): ...        # InvalidStatus con response.status_code == 401
async def test_rechaza_peticion_no_websocket(): ...  # GET HTTP normal → "400" en la primera línea
async def test_eco_con_tildes_y_emoji(): ...   # enviar "hola ñ 😀" → recibir "hola ñ 😀"
async def test_eco_de_1_mib(): ...             # "x" * 1_048_576 ida y vuelta, igual
async def test_mensaje_fragmentado(): ...      # await ws.send(["ho", "la"]) → recibir "hola"
async def test_ping_recibe_pong(): ...         # await (await ws.ping()) no lanza
async def test_binario_cierra_1003(): ...      # send(b"\x00") → ConnectionClosed con code 1003
async def test_demasiado_grande_cierra_1009(): ...  # max_mensaje=1024, enviar 2048 → code 1009
```

- [ ] **Step 3: Ejecutarlas y ver que fallan**

Run: `cd puente && pip install -e '.[dev]' && pytest tests/test_ws.py -v`
Expected: FAIL (`puente.ws` no existe)

- [ ] **Step 4: Implementar `puente/src/puente/ws.py`**

Aceptación con `base64(sha1(clave + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"))`.
Longitudes de 7, 16 y 64 bits. Trama de cierre con código de 2 bytes en
orden de red. Envío sin máscara y sin fragmentar. Las escrituras se
serializan con un `asyncio.Lock`.

- [ ] **Step 5: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest tests/test_ws.py -v`
Expected: 8 passed

- [ ] **Step 6: Commit**

```bash
git add puente/pyproject.toml puente/src/puente/__init__.py puente/src/puente/ws.py puente/tests/test_ws.py
git commit -m "feat(puente): servidor WebSocket mínimo con autenticación por token"
```

---

### Task 2: Protocolo, servidor, línea de comandos y `puente.info`

**Files:**
- Create: `puente/src/puente/protocolo.py`, `puente/src/puente/servidor.py`, `puente/src/puente/__main__.py`
- Create: `puente/tests/conftest.py`
- Test: `puente/tests/test_servidor.py`, `puente/tests/test_main.py`

**Interfaces:**
- Consumes: `aceptar`, `ConexionWS` (Tarea 1).
- Produces:
  - `puente.protocolo`: `class ErrorPuente(Exception): def __init__(self, codigo: str, mensaje: str)`; `Manejador = Callable[[dict, Conexion], Awaitable[dict]]`; `class Enrutador: def registrar(self, metodo: str, manejador: Manejador) -> None; async def despachar(self, texto: str, conexion: Conexion) -> str` (devuelve el JSON de respuesta; JSON inválido o sin `id`/`metodo` → `MENSAJE_INVALIDO` con `id: null`; método no registrado → `METODO_DESCONOCIDO`; `KeyError`/`TypeError`/`ValueError` en params → `PARAMS_INVALIDOS`; cualquier otra excepción → `INTERNO`, registrada en stderr).
  - `puente.servidor`:
    - `@dataclass class Config: token: str; raiz: Path; dir_estado: Path; puerto: int = 48765; max_mensaje: int = 16 * 1024 * 1024; max_cola_eventos: int = 1000; comando_wake_lock: list[str] = ["termux-wake-lock"]; comando_wake_unlock: list[str] = ["termux-wake-unlock"]; shell: str = <"$PREFIX/bin/bash" si existe PREFIX, si no "/bin/bash">; comando_pkg: str = "pkg"; comando_dpkg_query: str = "dpkg-query"`
    - `class Conexion: async def emitir(self, evento: str, params: dict) -> bool` (encola sin bloquear en una cola de tamaño `max_cola_eventos`; devuelve `False` si estaba llena y descarta el evento); `al_cerrar: list[Callable[[], None]]` (los módulos registran aquí su limpieza).
    - `class Servidor: def __init__(self, config: Config); enrutador: Enrutador; async def iniciar(self) -> int` (devuelve el puerto real; crea `raiz` y `dir_estado`); `async def detener(self) -> None`; `def cambiar_procesos_vivos(self, n: int) -> None` (lanza `comando_wake_lock` al pasar de 0 a ≥ 1 y `comando_wake_unlock` al volver a 0; ignora `FileNotFoundError`).
    - Método `puente.info` → `{"version", "protocolo", "raiz", "python", "termux": bool}` (`termux` = existe la variable `TERMUX_VERSION`).
  - `puente.__main__`: `def main(argv: list[str] | None = None) -> int`. Uso: `python -m puente --token-archivo RUTA [--puerto 48765] [--raiz ~/proyectos] [--dir-estado ~/.puente] [--version]`. Al escuchar imprime en stdout `puente 0.1.0 escuchando en 127.0.0.1:<puerto>` y vacía el búfer. Códigos de salida: `0` normal (SIGTERM/SIGINT detienen limpio), `2` argumentos inválidos, `3` puerto ocupado, `4` archivo de token inexistente, vacío o con permisos de grupo/otros (`st_mode & 0o077 != 0`).
  - `tests/conftest.py`:
    - fixture `autouse` `hogar_aislado`: `HOME=tmp_path/"hogar"` y `GIT_CONFIG_NOSYSTEM=1` (ninguna prueba toca la configuración real de git ni el home real).
    - fábricas `crear_puente(**cambios_config) -> Servidor` (en marcha en el puerto 0, con `raiz` y `dir_estado` en `tmp_path`, token `"prueba"`, comandos de wake lock apuntando a un script falso que escribe `lock`/`unlock` en `tmp_path/"wakelock.log"`; `cambios_config` sobrescribe campos de `Config`) y `crear_cliente(servidor) -> Cliente`.
    - fixtures `puente` (= `crear_puente()`) y `cliente` (= `crear_cliente(puente)`). `Cliente` tiene `async def llamar(metodo: str, **params) -> dict` (lanza `ErrorRemoto(codigo, mensaje)` si hay error) y `async def esperar_evento(nombre: str, condicion: Callable[[dict], bool] = lambda p: True, tiempo: float = 5.0) -> dict`, además de `async def reconectar()`. Las Tareas 3–8 usan estas fixtures.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
# test_servidor.py
async def test_info(cliente): r = await cliente.llamar("puente.info"); assert r["version"] == "0.1.0" and r["protocolo"] == 1
async def test_json_invalido_da_mensaje_invalido(cliente): ...   # enviar "{no json" crudo → error MENSAJE_INVALIDO, id None
async def test_metodo_desconocido(cliente): ...                   # ErrorRemoto.codigo == "METODO_DESCONOCIDO"
async def test_dos_clientes_a_la_vez(puente): ...                  # dos conexiones llaman puente.info en paralelo; ambas responden
async def test_token_incorrecto_401(puente): ...                   # "Bearer otro" → 401
# test_main.py (subproceso: python -m puente, PYTHONPATH=src)
def test_version(): ...                    # --version → stdout "puente 0.1.0", código 0
def test_token_con_permisos_abiertos(tmp_path): ...   # token 0o644 → código 4
def test_token_inexistente(tmp_path): ...  # → código 4
def test_puerto_ocupado(tmp_path): ...     # socket ya escuchando en ese puerto → código 3
def test_arranca_y_responde(tmp_path): ... # --puerto 0; leer la línea "escuchando en 127.0.0.1:<p>"; conectar; puente.info; SIGTERM → código 0
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_servidor.py tests/test_main.py -v`
Expected: FAIL (módulos inexistentes)

- [ ] **Step 3: Implementar `protocolo.py`, `servidor.py`, `__main__.py` y `conftest.py`**

Cada conexión tiene una tarea de lectura que despacha cada mensaje en su
propia tarea (una operación lenta no bloquea las demás) y una tarea de
escritura que vacía la cola de eventos y respuestas. Las respuestas no pasan
por el límite de la cola (nunca se descartan).

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): protocolo, servidor, línea de comandos y puente.info"
```

---

### Task 3: Archivos

**Files:**
- Create: `puente/src/puente/rutas.py`, `puente/src/puente/archivos.py`
- Modify: `puente/src/puente/servidor.py` (registrar `archivos.*`)
- Test: `puente/tests/test_rutas.py`, `puente/tests/test_archivos.py`

**Interfaces:**
- Consumes: `ErrorPuente`, `Enrutador.registrar`, `Config.raiz`, fixtures `puente`/`cliente`.
- Produces:
  - `puente.rutas.resolver(raiz: Path, relativa: str, seguir_enlace_final: bool = True) -> Path`: rechaza con `RUTA_INVALIDA` las rutas absolutas, las que tienen NUL y las que, normalizadas o con los enlaces resueltos, quedan fuera de `realpath(raiz)`. Con `seguir_enlace_final=False` no resuelve el último componente (para listar o borrar el propio enlace). Las Tareas 4–7 la usan para `cwd` y `repo`.
  - Métodos:
    - `archivos.listar {ruta}` → `{"entradas": [{"nombre", "tipo": "carpeta"|"archivo"|"enlace", "tamano", "modificado"}]}`, carpetas primero y luego por nombre sin distinguir mayúsculas (`casefold`), incluidos los ocultos.
    - `archivos.leer {ruta}` → `{"contenido", "codificacion": "utf-8"|"base64", "modificado"}`. Más de 8 MiB → `ARCHIVO_DEMASIADO_GRANDE`; si no es UTF-8 válido → base64; carpeta → `ES_CARPETA`.
    - `archivos.escribir {ruta, contenido, codificacion="utf-8", modificado_esperado=None}` → `{"modificado"}`. Si `modificado_esperado` no es `None` y el archivo no existe o su `st_mtime_ns` es distinto → `CONFLICTO`. Escritura atómica (temporal en la misma carpeta, `fsync`, mismos permisos que el original, `os.replace`). Carpeta padre inexistente → `NO_EXISTE`.
    - `archivos.crear {ruta, tipo: "archivo"|"carpeta"}` → `{}`; crea las carpetas padre; ya existe → `YA_EXISTE`.
    - `archivos.renombrar {desde, hasta}` → `{}`; destino existente → `YA_EXISTE`.
    - `archivos.borrar {ruta}` → `{}`; recursivo; un enlace se borra sin seguirlo; `""` → `RUTA_INVALIDA`.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
# test_rutas.py
def test_rechaza_absoluta(tmp_path): ...          # "/etc/passwd" → RUTA_INVALIDA
def test_rechaza_subir_fuera(tmp_path): ...       # "../x" y "a/../../x" → RUTA_INVALIDA
def test_acepta_normalizable(tmp_path): ...       # "a/../b" → tmp_path/"b"
def test_vacia_es_la_raiz(tmp_path): ...          # "" → tmp_path
# test_archivos.py
async def test_listar_ordena_carpetas_primero(cliente): ...       # crear "b.txt", "A", "a.txt", ".oculto" → ["A", ".oculto", "a.txt", "b.txt"] con tipos correctos
async def test_escribir_y_leer_ida_y_vuelta(cliente): ...
async def test_ruta_con_tildes_y_espacios(cliente): ...          # "mi proyecto/ñandú 😀.py" crear, escribir "print('á')", leer igual, listar muestra el nombre exacto
async def test_leer_binario_da_base64(cliente): ...              # bytes b"\xff\x00" → codificacion "base64", decodifica igual
async def test_leer_grande_da_error(cliente): ...                # 8 MiB + 1 → ARCHIVO_DEMASIADO_GRANDE
async def test_escribir_con_modificado_viejo_da_conflicto(cliente): ...  # leer, modificar el archivo desde fuera (os.utime con +1 s), escribir con el modificado viejo → CONFLICTO y el contenido de fuera intacto
async def test_escribir_conserva_permisos(cliente): ...          # archivo 0o755 sigue 0o755 tras escribir
async def test_crear_existente_da_ya_existe(cliente): ...
async def test_renombrar_y_borrar_carpeta(cliente): ...
async def test_enlace_que_sale_de_la_raiz(cliente, puente, tmp_path): ...  # enlace "fuera" → carpeta fuera de la raíz: listar lo muestra como "enlace"; leer "fuera/x" → RUTA_INVALIDA; borrar "fuera" borra solo el enlace
async def test_borrar_raiz_prohibido(cliente): ...               # "" → RUTA_INVALIDA
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_rutas.py tests/test_archivos.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `rutas.py` y `archivos.py` y registrarlos en `Servidor`**

Las operaciones de disco se ejecutan con `asyncio.to_thread`.

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): operaciones de archivos confinadas a la raíz"
```

---

### Task 4: Vigilar cambios de archivos

**Files:**
- Create: `puente/src/puente/vigilante.py`
- Modify: `puente/src/puente/servidor.py` (registrar `archivos.vigilar` y `archivos.dejar_de_vigilar`)
- Test: `puente/tests/test_vigilante.py`

**Interfaces:**
- Consumes: `resolver`, `Conexion.emitir`, `Conexion.al_cerrar`.
- Produces:
  - `archivos.vigilar {ruta, intervalo=1.0}` → `{"vigilancia_id"}`. Evento `archivos.cambio {"vigilancia_id", "rutas": [relativas a la raíz, ordenadas], "truncado": bool}` con lo creado, modificado o borrado desde la última pasada.
  - `archivos.dejar_de_vigilar {vigilancia_id}` → `{}`. La vigilancia también termina al cerrarse la conexión.
  - Se ignoran las carpetas `.git`, `node_modules`, `target`, `build`, `__pycache__`, `.venv` y `.gradle`, **pero** sí se vigilan `.git/HEAD` y `.git/index` (para que el panel Git se actualice tras un commit desde la terminal). Máximo 50 000 entradas por pasada; al superarlo se deja de recorrer y `truncado` es `true`.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
async def test_avisa_archivo_creado(cliente): ...      # vigilar "p"; crear p/nuevo.py desde fuera → evento con "p/nuevo.py"
async def test_avisa_modificado_y_borrado(cliente): ...
async def test_ignora_node_modules(cliente): ...       # escribir p/node_modules/x.js → no hay evento en 2.5 s con esa ruta
async def test_avisa_cambio_de_git_head(cliente): ...  # git init p; git commit desde fuera → evento con "p/.git/HEAD" o "p/.git/index"
async def test_dejar_de_vigilar(cliente): ...          # tras dejar_de_vigilar no llegan eventos
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_vigilante.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `vigilante.py`**

Sondeo con `os.scandir` en un hilo. Instantánea `{ruta: (mtime_ns, tamaño, es_carpeta)}` y diferencia con la anterior. Solo se emite si hay cambios.

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): vigilancia de cambios de archivos por sondeo"
```

---

### Task 5: Sesiones (terminales y procesos)

**Files:**
- Create: `puente/src/puente/sesiones.py`
- Modify: `puente/src/puente/servidor.py` (crear `GestorSesiones` y registrar `sesiones.*`)
- Test: `puente/tests/test_sesiones.py`

**Interfaces:**
- Consumes: `resolver`, `Config` (`shell`, `max_cola_eventos`), `Servidor.cambiar_procesos_vivos`, `Conexion.emitir`, `Conexion.al_cerrar`.
- Produces:
  - `class Historial: def __init__(self, capacidad: int = 256 * 1024); def agregar(self, datos: bytes) -> None; def contenido(self) -> bytes` (conserva los últimos `capacidad` bytes).
  - `class GestorSesiones` con `def abrir(self, tipo: str, comando: str | None, cwd: Path, columnas: int = 80, filas: int = 24, env_extra: dict[str, str] | None = None, conexion: Conexion | None = None) -> str` (devuelve `sesion_id`; si se pasa `conexion`, queda enganchada desde el primer byte). Las Tareas 6 y 7 lo usan para clonar, push, pull, instalar y quitar.
  - Métodos:
    - `sesiones.abrir {tipo: "terminal"|"proceso", comando?, cwd="", columnas=80, filas=24}` → `{"sesion_id"}`. `terminal` ejecuta `[shell, "-l"]`; `proceso` ejecuta `[shell, "-lc", comando]`. Entorno: el del puente + `TERM=xterm-256color`, `COLORTERM=truecolor` + `env_extra`. PTY real con `pty.fork()`; el hijo es líder de su propia sesión.
    - `sesiones.adjuntar {sesion_id}` → `{"historial_b64", "viva", "codigo_salida"}` y engancha la conexión.
    - `sesiones.escribir {sesion_id, datos_b64}`, `sesiones.redimensionar {sesion_id, columnas, filas}` (`TIOCSWINSZ`), `sesiones.senal {sesion_id, senal: "INT"|"TERM"|"KILL"}` (`os.killpg`), `sesiones.cerrar {sesion_id}` (TERM, y KILL a los 2 s si sigue viva; la quita de la lista) → `{}`.
    - `sesiones.listar` → `{"sesiones": [{"sesion_id", "tipo", "comando", "cwd", "viva", "codigo_salida", "creada"}]}`. Nunca incluye `env_extra`.
  - Eventos a las conexiones enganchadas: `sesion.salida {sesion_id, datos_b64}`, `sesion.terminada {sesion_id, codigo_salida}`, `sesion.url {sesion_id, url}` (una vez por URL distinta) y `sesion.desincronizada {sesion_id}` (cuando se descartó salida por cola llena; la app vuelve a llamar a `adjuntar`).
  - `codigo_salida`: el código de salida normal; si murió por una señal, `128 + número de señal`.
  - URLs: sobre la salida sin secuencias ANSI, la expresión `https?://(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1\]):(\d{2,5})` se normaliza a `http://127.0.0.1:<puerto>/`. Se revisan también los últimos 512 caracteres del trozo anterior, para no perder una URL partida en dos trozos.
  - Máximo 20 sesiones: al abrir la 21.ª se descarta la terminada más antigua; si todas están vivas → `DEMASIADAS_SESIONES`.
  - Llama a `Servidor.cambiar_procesos_vivos(n)` cada vez que cambia el número de sesiones vivas.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
async def test_terminal_ejecuta_echo(cliente): ...          # abrir terminal; escribir "echo hola-$((1+1))\n" → salida contiene "hola-2"
async def test_proceso_codigo_de_salida(cliente): ...       # comando "exit 3" → sesion.terminada codigo_salida 3
async def test_programa_interactivo(cliente): ...           # 'read -p "Nombre: " n; echo "Hola $n"' → esperar "Nombre:", escribir "Ana\n" → "Hola Ana"
async def test_ctrl_c_interrumpe(cliente): ...              # "sleep 30"; escribir "\x03" → codigo_salida 130
async def test_senal_term(cliente): ...                     # "sleep 30"; senal TERM → codigo_salida 143
async def test_redimensionar(cliente): ...                  # "sleep 0.5; stty size"; redimensionar 100x40 antes → salida "40 100"
async def test_detecta_url_de_vite(cliente): ...            # 'printf "  Local:   http://localhost:5173/\n"' → sesion.url "http://127.0.0.1:5173/"
async def test_sesion_sobrevive_a_la_desconexion(cliente): ...  # 'for i in 1 2 3; do echo l$i; sleep 0.3; done'; reconectar enseguida; esperar 1.5 s; listar la incluye; adjuntar → historial con l1, l2 y l3, codigo_salida 0
async def test_historial_acotado(cliente): ...              # "head -c 1000000 /dev/zero | tr '\\0' a"; adjuntar → len(historial) <= 262144 y termina en "a"
async def test_cliente_lento_recibe_desincronizada(crear_puente, crear_cliente): ...  # crear_puente(max_cola_eventos=5); 'seq 1 5000' sin leer eventos; luego llega sesion.desincronizada y adjuntar trae "5000"
async def test_cwd_con_tildes(cliente): ...                 # crear "mi proyecto/ñandú"; proceso "pwd" con ese cwd → salida termina en "mi proyecto/ñandú"
async def test_wake_lock(cliente, tmp_path): ...            # abrir "sleep 1" → wakelock.log tiene "lock"; al terminar → "unlock"
async def test_limite_de_sesiones(cliente): ...             # 20 procesos "sleep 30" vivos; la 21.ª → DEMASIADAS_SESIONES
async def test_sesion_inexistente(cliente): ...             # escribir en "nope" → SESION_NO_EXISTE
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_sesiones.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `sesiones.py`**

Lectura del PTY con `loop.add_reader` sobre el descriptor maestro (lecturas de
hasta 64 KiB; `EIO`/EOF significa que terminó), y `os.waitpid` en un hilo para
obtener el código. Toda la salida va al `Historial` antes de emitirse.

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): sesiones PTY que sobreviven a la desconexión"
```

---

### Task 6: Git

**Files:**
- Create: `puente/src/puente/git.py`
- Modify: `puente/src/puente/servidor.py` (registrar `git.*`; al iniciar, crear `dir_estado/askpass.sh` con permisos 0o700)
- Test: `puente/tests/test_git_estado.py` (análisis puro), `puente/tests/test_git.py`

**Interfaces:**
- Consumes: `resolver`, `GestorSesiones.abrir`, `Config.dir_estado`.
- Produces:
  - `def parsear_estado(salida: bytes) -> dict`: analiza `git status --porcelain=v2 --branch -z` y devuelve `{"rama": str | None, "commit": str | None, "upstream": str | None, "adelante": int, "atras": int, "cambios": [{"ruta", "original": str | None, "indice": str, "arbol": str, "conflicto": bool, "sin_seguimiento": bool}]}`. `rama` es `None` con HEAD separado (`(detached)`); `commit` es `None` en un repo sin commits (`(initial)`).
  - Métodos (`repo` es una ruta relativa a la raíz; si no es un repositorio → `NO_ES_REPO`; los errores de git → `GIT_ERROR` con el mensaje de git):
    - `git.estado {repo}` → resultado de `parsear_estado`
    - `git.diff {repo, ruta, preparado=false}` → `{"texto"}` (sin seguimiento: `git diff --no-index -- /dev/null <ruta>`, donde el código 1 es normal)
    - `git.preparar {repo, rutas}` / `git.quitar {repo, rutas}` → `{}` (`git add --`; `git restore --staged --`, o `git rm --cached -r -q --` si el repo aún no tiene commits)
    - `git.commit {repo, mensaje}` → `{"hash"}`. Mensaje vacío → `PARAMS_INVALIDOS`. Si falta nombre o correo → `SIN_IDENTIDAD`.
    - `git.configurar_identidad {nombre, correo}` → `{}` (`git config --global`)
    - `git.ramas {repo}` → `{"ramas": [{"nombre", "actual": bool}]}`
    - `git.cambiar_rama {repo, nombre, crear=false}` → `{}` (`git switch [-c]`)
    - `git.iniciar {repo}` → `{}` (`git init -b main`)
    - `git.clonar {url, destino, credenciales?}`, `git.push {repo, credenciales?}`, `git.pull {repo, credenciales?}` → `{"sesion_id"}` de una sesión de proceso (`git clone --progress -- <url> <destino>` con `cwd` en la raíz; destino existente → `YA_EXISTE`; `git push -u origin HEAD`; `git pull --no-rebase`), enganchada a la conexión que llama.
  - `credenciales = {"usuario", "token"}` se pasa solo como `env_extra`: `GIT_ASKPASS=<dir_estado>/askpass.sh`, `GIT_TERMINAL_PROMPT=0`, `PUENTE_GIT_USUARIO`, `PUENTE_GIT_TOKEN`. `askpass.sh` imprime el usuario si su primer argumento empieza por `Username` y el token en cualquier otro caso. Todos los comandos git llevan `GIT_TERMINAL_PROMPT=0`.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
# test_git_estado.py (bytes fijos)
def test_rama_upstream_y_ab(): ...      # "# branch.oid abc\0# branch.head main\0# branch.upstream origin/main\0# branch.ab +2 -1\0" → rama "main", adelante 2, atras 1
def test_modificado_y_preparado(): ...  # "1 M. N... 100644 100644 100644 h1 h2 a.py\0" → indice "M", arbol ".", conflicto False
def test_renombrado(): ...              # entrada "2 R. … nuevo.py\0viejo.py\0" → ruta "nuevo.py", original "viejo.py"
def test_conflicto(): ...               # entrada "u UU …" → conflicto True
def test_sin_seguimiento_con_tildes(): ...  # "? ñandú.py\0" → sin_seguimiento True, ruta "ñandú.py"
def test_detached_e_inicial(): ...      # "# branch.oid (initial)\0# branch.head (detached)\0" → commit None, rama None
# test_git.py (repos reales en tmp; remoto "desnudo" con file://)
async def test_flujo_preparar_commit(cliente): ...   # iniciar, configurar_identidad, crear archivo, estado (sin seguimiento), preparar, commit → hash de 40 caracteres; estado sin cambios
async def test_commit_sin_identidad(cliente): ...  # sin llamar a configurar_identidad (HOME aislado y vacío) → SIN_IDENTIDAD
async def test_quitar_en_repo_sin_commits(cliente): ...
async def test_ramas_y_cambiar(cliente): ...         # cambiar_rama "nueva" crear=True → ramas marca "nueva" como actual
async def test_clonar_push_pull(cliente): ...        # clonar file://…/remoto.git → sesion.terminada 0; commit + push → 0; pull en otro clon → recibe el commit
async def test_pull_con_conflicto(cliente): ...      # dos clones cambian la misma línea; pull → codigo_salida != 0; estado marca conflicto en el archivo
async def test_no_es_repo(cliente): ...              # estado en carpeta normal → NO_ES_REPO
def test_askpass_imprime_usuario_y_token(tmp_path): ...  # ejecutar askpass.sh con las variables → "Username for 'https://x'" da el usuario; "Password for …" da el token
async def test_token_no_aparece_en_listar(cliente): ... # push con credenciales; sesiones.listar en JSON no contiene el token
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_git_estado.py tests/test_git.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `git.py`**

Los comandos cortos usan `asyncio.create_subprocess_exec("git", "-C", repo, …)`, con la salida decodificada como UTF-8 con `surrogateescape`. Los largos pasan por `GestorSesiones.abrir(tipo="proceso", comando=shlex.join([...]), …)`.

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): operaciones Git y credenciales por GIT_ASKPASS"
```

---

### Task 7: Paquetes de lenguajes

**Files:**
- Create: `puente/src/puente/paquetes.py`
- Modify: `puente/src/puente/servidor.py` (registrar `paquetes.*`)
- Test: `puente/tests/test_paquetes.py`

**Interfaces:**
- Consumes: `GestorSesiones.abrir`, `Config.comando_pkg`, `Config.comando_dpkg_query`.
- Produces:
  - `CATALOGO: dict[str, list[str]] = {"python": ["python"], "javascript": ["nodejs-lts"], "java": ["openjdk-21", "maven", "gradle"], "cpp": ["clang", "cmake", "make"], "rust": ["rust"]}`; `REQUERIDOS = {"python"}` (el puente lo necesita).
  - `paquetes.catalogo` → `{"lenguajes": [{"id", "paquetes", "instalado": bool (todos instalados), "version": str | None (la del primer paquete), "tamano_kib": int (suma de Installed-Size de los instalados)}]}`. Usa `dpkg-query -W -f '${Package}\t${db:Status-Status}\t${Version}\t${Installed-Size}\n' <paquetes…>`; el código 1 es normal cuando falta alguno.
  - `paquetes.instalar {lenguaje}` → `{"sesion_id"}` (proceso `pkg install -y <paquetes…>`). `paquetes.quitar {lenguaje}` → `{"sesion_id"}` (`pkg uninstall -y <paquetes…>`); para `python` → `REQUERIDO_POR_PUENTE`. Lenguaje fuera del catálogo → `LENGUAJE_DESCONOCIDO`.

- [ ] **Step 1: Escribir las pruebas que fallan**

Fixture `cliente` local del módulo, hecha con `crear_puente(comando_dpkg_query=…, comando_pkg=…)` y `crear_cliente`, con los comandos apuntando a scripts en `tmp_path/bin`. El `dpkg-query` falso imprime líneas fijas para `python` (3.13.1, 120000 KiB) y `openjdk-21` (21.0.5, 200000 KiB) y sale con 1. El `pkg` falso imprime `pkg <args>`.

```python
async def test_catalogo_estado(cliente): ...   # python instalado True, version "3.13.1", tamano_kib 120000; java instalado False (faltan maven y gradle), tamano_kib 200000; rust instalado False, version None
async def test_instalar_java(cliente): ...     # sesion.salida contiene "pkg install -y openjdk-21 maven gradle"; codigo_salida 0
async def test_quitar_python_prohibido(cliente): ...  # → REQUERIDO_POR_PUENTE
async def test_lenguaje_desconocido(cliente): ...     # "cobol" → LENGUAJE_DESCONOCIDO
```

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_paquetes.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `paquetes.py`**

- [ ] **Step 4: Ejecutarlas y ver que pasan**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente
git commit -m "feat(puente): catálogo e instalación de lenguajes con pkg"
```

---

### Task 8: Empaquetado `puente.pyz` y prueba de punta a punta

**Files:**
- Create: `puente/tools/empaquetar.py`
- Create: `puente/README.md` (uso, protocolo resumido, cómo probar)
- Modify: `.gitignore` (`puente/dist/`)
- Test: `puente/tests/test_empaquetado.py`

**Interfaces:**
- Consumes: `main` (Tarea 2) y todos los métodos.
- Produces: `python tools/empaquetar.py` → `puente/dist/puente.pyz` (con `zipapp.create_archive`, `main="puente.__main__:main"`, `interpreter="/usr/bin/env python3"`, `compressed=True`, sin `__pycache__`). El plan 3 lo incluye en la app y lo instala con `RUN_COMMAND`.

- [ ] **Step 1: Escribir las pruebas que fallan**

```python
def test_pyz_version(pyz): ...           # python dist/puente.pyz --version → "puente 0.1.0"
def test_pyz_pequeno(pyz): ...           # tamaño < 200 KiB
async def test_pyz_de_punta_a_punta(pyz, tmp_path): ...  # arrancar el pyz con --puerto 0, token 0o600 y raíz en tmp; leer el puerto; conectar con websockets; puente.info; archivos.crear + escribir + leer; sesiones.abrir terminal "echo ok" → "ok"; SIGTERM → código 0
```
(La fixture `pyz` ejecuta `tools/empaquetar.py` una vez por sesión de pruebas).

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `cd puente && pytest tests/test_empaquetado.py -v`
Expected: FAIL

- [ ] **Step 3: Implementar `tools/empaquetar.py` y `README.md`**

- [ ] **Step 4: Ejecutar toda la batería**

Run: `cd puente && pytest -v`
Expected: todas pasan

- [ ] **Step 5: Commit**

```bash
git add puente .gitignore
git commit -m "feat(puente): empaquetado puente.pyz y prueba de punta a punta"
```
