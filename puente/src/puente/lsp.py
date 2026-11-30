"""Canal LSP: lanza servidores de lenguaje de una lista cerrada y reenvía sus mensajes.

Cada servidor habla JSON-RPC por sus tuberías (``Content-Length`` + JSON). El puente
no interpreta los mensajes: los escribe en orden (``lsp.enviar``) y emite cada uno
que llega (evento ``lsp.mensaje``). Un servidor pertenece a la conexión que lo
arrancó. Si la app dio un ``cliente_id``, al caerse la conexión el servidor se conserva
``gracia_lsp`` segundos: la app, al reconectar, lo reclama con ``lsp.reanudar`` (reiniciar
Pyright cuesta CPU y memoria justo cuando el teléfono va peor). Sin ``cliente_id`` (o al
caducar la gracia) se mata, como siempre.
"""

import asyncio
import json
import logging
import os
import secrets
import shutil
import signal
from dataclasses import dataclass
from pathlib import Path
from typing import TYPE_CHECKING

from puente.protocolo import ErrorPuente
from puente.rutas import resolver

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

log = logging.getLogger("puente")

MAX_SERVIDORES = 6
MAX_CUERPO = 64 * 1024 * 1024
TIEMPO_ESCRITURA = 10.0
NO_INSTALADO = "No está instalado. Instálalo en Ajustes → Lenguajes → Python (Complementos)."
NOMBRES = {"pyright": "Pyright", "pyrefly": "Pyrefly", "ruff": "Ruff"}


def _directorio_herramientas_uv() -> Path:
    """Donde ``uv tool install`` deja cada herramienta (como lo calcula uv)."""
    if os.environ.get("UV_TOOL_DIR"):
        return Path(os.environ["UV_TOOL_DIR"])
    datos = os.environ.get("XDG_DATA_HOME") or os.path.join(os.path.expanduser("~"), ".local", "share")
    return Path(datos) / "uv" / "tools"


def ruta_pyright() -> Path | None:
    """``langserver.index.js`` de ``uv tool install pyright`` (la rueda de PyPI trae Pyright entero)."""
    base = _directorio_herramientas_uv() / "pyright" / "lib"
    def version(js: Path) -> tuple[int, ...]:
        # «python3.13» > «python3.9» (como números, no como texto).
        nombre = js.parents[3].name.removeprefix("python")
        return tuple(int(p) for p in nombre.split(".") if p.isdigit())

    for js in sorted(base.glob("python*/site-packages/pyright/dist/langserver.index.js"), key=version, reverse=True):
        if js.is_file():
            return js
    return None


def comandos_por_defecto() -> dict[str, list[str] | None]:
    """Cómo se lanza cada servidor; ``None`` si no está instalado."""
    node = shutil.which("node")
    js = ruta_pyright()
    pyrefly = shutil.which("pyrefly")
    ruff = shutil.which("ruff")
    return {
        # Sin npm: Node de Termux ejecuta el Pyright que trae la rueda de PyPI.
        "pyright": [node, str(js), "--stdio"] if node and js else None,
        "pyrefly": [pyrefly, "lsp"] if pyrefly else None,
        "ruff": [ruff, "server"] if ruff else None,
    }


def _no_instalado(nombre: str) -> ErrorPuente:
    return ErrorPuente("NO_INSTALADO", f"{NOMBRES.get(nombre, nombre)}: {NO_INSTALADO}")


MEMORIA_NODE_MB = 1024


def _entorno_acotado() -> dict[str, str]:
    """El entorno del servidor de lenguaje, con un tope de memoria para Node (Pyright).

    En un teléfono, un Pyright que crece sin límite acaba congelando todo, también al puente.
    """
    entorno = dict(os.environ)
    actual = entorno.get("NODE_OPTIONS", "")
    if "--max-old-space-size" not in actual:
        entorno["NODE_OPTIONS"] = f"{actual} --max-old-space-size={MEMORIA_NODE_MB}".strip()
    return entorno


def _bajar_prioridad() -> None:
    """Corre antes de ejecutar el servidor de lenguaje: que no le quite la CPU al puente."""
    try:
        os.nice(10)
    except OSError:
        pass


@dataclass(eq=False)
class ServidorLsp:
    id: str
    nombre: str
    proc: asyncio.subprocess.Process
    conexion: "Conexion | None"
    proyecto: Path
    lectora: asyncio.Task | None = None
    descartados: int = 0
    cliente_id: str | None = None
    nombre_proyecto: str = ""
    caducidad: asyncio.TimerHandle | None = None
    matado_por_nosotros: bool = False


class ModuloLsp:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor
        self._vivos: dict[str, ServidorLsp] = {}

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("lsp.iniciar", self._iniciar)
        r("lsp.enviar", self._enviar)
        r("lsp.detener", self._detener)
        r("lsp.reanudar", self._reanudar)

    def hay_vivos(self) -> bool:
        """Si queda algún servidor de lenguaje en marcha (también los que esperan a que la app vuelva)."""
        return any(v.proc.returncode is None for v in self._vivos.values())

    def _comandos(self) -> dict[str, list[str] | None]:
        config = self._servidor.config
        if config.comandos_lsp is not None:
            return config.comandos_lsp
        return comandos_por_defecto()

    async def _iniciar(self, params: dict, conexion: "Conexion") -> dict:
        nombre = params["servidor"]
        proyecto = params["proyecto"]
        if not isinstance(nombre, str) or not isinstance(proyecto, str):
            raise TypeError("servidor/proyecto")
        comandos = self._comandos()
        if nombre not in comandos:
            raise ErrorPuente("SERVIDOR_DESCONOCIDO", f"Servidor de lenguaje desconocido: {nombre}.")
        argv = comandos[nombre]
        if argv is None:
            raise _no_instalado(nombre)
        cliente_id = self._cliente_id(params, obligatorio=False)
        cwd = resolver(self._servidor.config.raiz, proyecto)
        if not cwd.is_dir():
            raise ErrorPuente("NO_EXISTE", "El proyecto no existe.")
        # La app vuelve a pedir el mismo servidor si se reabre (o tras una caída): el anterior sobra.
        for viejo in [
            v for v in self._vivos.values()
            if v.nombre == nombre and v.proyecto == cwd
            # También el que quedó en gracia aunque la app (reiniciada) traiga otro cliente_id: nadie lo reclamará
            # y dos Pyright a la vez, justo en el peor momento, gastarían memoria de más.
            and (v.conexion is conexion or v.conexion is None or (cliente_id is not None and v.cliente_id == cliente_id))
        ]:
            self._matar(viejo)
            self._vivos.pop(viejo.id, None)
        if len(self._vivos) >= MAX_SERVIDORES:
            raise ErrorPuente("DEMASIADOS", "Hay demasiados servidores de lenguaje abiertos.")
        try:
            proc = await asyncio.create_subprocess_exec(
                *argv,
                stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.DEVNULL,
                cwd=cwd,
                start_new_session=True,
                env=_entorno_acotado(),
                preexec_fn=_bajar_prioridad,
            )
        except FileNotFoundError:
            raise _no_instalado(nombre)
        except OSError as e:
            raise ErrorPuente("INTERNO", f"No se pudo iniciar {nombre}: {e.strerror or e}.")
        s = ServidorLsp(secrets.token_hex(8), nombre, proc, conexion, cwd, cliente_id=cliente_id, nombre_proyecto=proyecto)
        self._vivos[s.id] = s
        conexion.al_cerrar.append(lambda: self._soltar(s, conexion))
        s.lectora = asyncio.get_running_loop().create_task(self._leer(s))
        log.info("Servidor de lenguaje %s iniciado en %s", nombre, cwd.name)
        return {"lsp_id": s.id, "ruta": os.path.realpath(cwd)}

    @staticmethod
    def _cliente_id(params: dict, obligatorio: bool) -> str | None:
        valor = params.get("cliente_id") if not obligatorio else params["cliente_id"]
        if valor is None:
            return None
        if not isinstance(valor, str):
            raise TypeError("cliente_id")
        if not valor or len(valor) > 128:
            raise ValueError("cliente_id")
        return valor

    def _soltar(self, s: ServidorLsp, conexion: "Conexion") -> None:
        """La conexión [conexion] se cerró: el servidor se conserva un rato si alguien puede reclamarlo."""
        if s.conexion is not conexion:
            return  # ya lo reclamó otra conexión
        gracia = self._servidor.config.gracia_lsp
        if s.cliente_id is None or gracia <= 0 or s.proc.returncode is not None:
            self._matar(s)
            return
        s.conexion = None
        s.caducidad = asyncio.get_running_loop().call_later(gracia, self._caducar, s)
        log.info("Servidor de lenguaje %s en espera %.0f s: la app puede reanudarlo", s.nombre, gracia)

    def _caducar(self, s: ServidorLsp) -> None:
        if s.conexion is None and s.proc.returncode is None:
            log.info("Servidor de lenguaje %s: la app no volvió; se apaga", s.nombre)
            self._matar(s)

    async def _reanudar(self, params: dict, conexion: "Conexion") -> dict:
        """Une a esta conexión los servidores que arrancó antes el mismo ``cliente_id``."""
        cliente_id = self._cliente_id(params, obligatorio=True)
        salida = []
        for s in list(self._vivos.values()):
            if s.cliente_id != cliente_id or s.proc.returncode is not None:
                continue
            if s.caducidad is not None:
                s.caducidad.cancel()
                s.caducidad = None
            if s.conexion is not conexion:
                conexion.al_cerrar.append(lambda s=s: self._soltar(s, conexion))
            s.conexion = conexion
            salida.append({"lsp_id": s.id, "servidor": s.nombre, "proyecto": s.nombre_proyecto, "ruta": os.path.realpath(s.proyecto)})
            log.info("Servidor de lenguaje %s reanudado", s.nombre)
        return {"servidores": salida}

    def _obtener(self, params: dict, conexion: "Conexion") -> ServidorLsp:
        lsp_id = params["lsp_id"]
        if not isinstance(lsp_id, str):
            raise TypeError("lsp_id")
        s = self._vivos.get(lsp_id)
        if s is None or s.conexion is not conexion:
            raise ErrorPuente("NO_EXISTE", "Ese servidor de lenguaje ya no existe.")
        return s

    async def _enviar(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params, conexion)
        mensaje = params["mensaje"]
        if not isinstance(mensaje, dict):
            raise ErrorPuente("PARAMS_INVALIDOS", "«mensaje» debe ser un objeto.")
        cuerpo = json.dumps(mensaje, ensure_ascii=False).encode()
        stdin = s.proc.stdin
        if stdin is None or stdin.is_closing():
            raise ErrorPuente("NO_EXISTE", "Ese servidor de lenguaje ya no existe.")
        # Se escribe antes de ceder el control: los mensajes llegan en el orden recibido.
        stdin.write(b"Content-Length: %d\r\n\r\n" % len(cuerpo) + cuerpo)
        try:
            await asyncio.wait_for(stdin.drain(), TIEMPO_ESCRITURA)
        except (ConnectionError, OSError):
            raise ErrorPuente("NO_EXISTE", "Ese servidor de lenguaje ya no existe.")
        except TimeoutError:
            raise ErrorPuente("INTERNO", "El servidor de lenguaje no lee sus mensajes.")
        return {}

    async def _detener(self, params: dict, conexion: "Conexion") -> dict:
        self._matar(self._obtener(params, conexion))
        return {}

    def _matar(self, s: ServidorLsp) -> None:
        s.matado_por_nosotros = True
        if s.caducidad is not None:
            s.caducidad.cancel()
            s.caducidad = None
        if s.proc.returncode is None:
            try:
                os.killpg(s.proc.pid, signal.SIGKILL)
            except (ProcessLookupError, PermissionError):
                pass

    async def cerrar_todos(self) -> None:
        servidores = list(self._vivos.values())
        for s in servidores:
            self._matar(s)
        tareas = [s.lectora for s in servidores if s.lectora is not None]
        if tareas:
            await asyncio.wait(tareas, timeout=2)

    async def _leer(self, s: ServidorLsp) -> None:
        lector = s.proc.stdout
        try:
            while True:
                longitud = None
                while True:
                    linea = await lector.readline()
                    if not linea:
                        raise EOFError
                    if linea in (b"\r\n", b"\n"):
                        break
                    nombre, _, valor = linea.decode("ascii", "replace").partition(":")
                    if nombre.strip().lower() == "content-length":
                        try:
                            longitud = int(valor.strip())
                        except ValueError:
                            longitud = None
                if longitud is None or not 0 <= longitud <= MAX_CUERPO:
                    continue  # cabecera rota: se busca la siguiente
                cuerpo = await lector.readexactly(longitud)
                try:
                    mensaje = json.loads(cuerpo)
                except ValueError:
                    continue
                if not isinstance(mensaje, dict):
                    continue
                destino = s.conexion
                if destino is None or not destino.emitir_ya("lsp.mensaje", {"lsp_id": s.id, "mensaje": mensaje}):
                    s.descartados += 1
                    if s.descartados == 1:
                        log.warning("Se descartan mensajes de %s: la app no los recoge", s.nombre)
        except (EOFError, asyncio.IncompleteReadError, ConnectionError, ValueError):
            pass  # el servidor cerró su salida (o una línea enorme): se da por terminado
        finally:
            self._matar(s)
            codigo = await s.proc.wait()
            self._vivos.pop(s.id, None)
            if s.conexion is not None:
                s.conexion.emitir_ya("lsp.terminado", {"lsp_id": s.id, "codigo": codigo})
            ajena = " (¡no fuimos nosotros: lo mató Android o se quedó sin memoria!)" if codigo == -9 and not s.matado_por_nosotros else ""
            log.info("Servidor de lenguaje %s terminado (código %s)%s", s.nombre, codigo, ajena)


def registrar(servidor: "Servidor") -> ModuloLsp:
    modulo = ModuloLsp(servidor)
    modulo.registrar()
    return modulo
