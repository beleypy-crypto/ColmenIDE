"""Canal LSP: lanza servidores de lenguaje de una lista cerrada y reenvía sus mensajes.

Cada servidor habla JSON-RPC por sus tuberías (``Content-Length`` + JSON). El puente
no interpreta los mensajes: los escribe en orden (``lsp.enviar``) y emite cada uno
que llega (evento ``lsp.mensaje``). Un servidor pertenece a la conexión que lo
arrancó: si la conexión se cierra, se mata (al volver, la app arranca otro).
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
NO_INSTALADO = (
    "No está instalada la ayuda para Python (Pyright y Ruff). "
    "Instálala en Ajustes → Lenguajes."
)


def comandos_por_defecto(dir_node_modules: Path) -> dict[str, list[str] | None]:
    """Cómo se lanza cada servidor; ``None`` si no está instalado."""
    node = shutil.which("node")
    pyright = dir_node_modules / "pyright" / "langserver.index.js"
    ruff = shutil.which("ruff")
    return {
        # Con node directamente: no depende de cómo resuelva Android el «#!» del guion.
        "pyright": [node, str(pyright), "--stdio"] if node and pyright.is_file() else None,
        "ruff": [ruff, "server"] if ruff else None,
    }


@dataclass(eq=False)
class ServidorLsp:
    id: str
    nombre: str
    proc: asyncio.subprocess.Process
    conexion: "Conexion"
    proyecto: Path
    lectora: asyncio.Task | None = None
    descartados: int = 0


class ModuloLsp:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor
        self._vivos: dict[str, ServidorLsp] = {}

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("lsp.iniciar", self._iniciar)
        r("lsp.enviar", self._enviar)
        r("lsp.detener", self._detener)

    def _comandos(self) -> dict[str, list[str] | None]:
        config = self._servidor.config
        if config.comandos_lsp is not None:
            return config.comandos_lsp
        return comandos_por_defecto(config.dir_node_modules)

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
            raise ErrorPuente("NO_INSTALADO", NO_INSTALADO)
        cwd = resolver(self._servidor.config.raiz, proyecto)
        if not cwd.is_dir():
            raise ErrorPuente("NO_EXISTE", "El proyecto no existe.")
        # La app vuelve a pedir el mismo servidor si se reabre: el anterior sobra.
        for viejo in [v for v in self._vivos.values() if v.nombre == nombre and v.proyecto == cwd and v.conexion is conexion]:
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
            )
        except FileNotFoundError:
            raise ErrorPuente("NO_INSTALADO", NO_INSTALADO)
        except OSError as e:
            raise ErrorPuente("INTERNO", f"No se pudo iniciar {nombre}: {e.strerror or e}.")
        s = ServidorLsp(secrets.token_hex(8), nombre, proc, conexion, cwd)
        self._vivos[s.id] = s
        conexion.al_cerrar.append(lambda: self._matar(s))
        s.lectora = asyncio.get_running_loop().create_task(self._leer(s))
        log.info("Servidor de lenguaje %s iniciado en %s", nombre, cwd.name)
        return {"lsp_id": s.id, "ruta": os.path.realpath(cwd)}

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
                if not s.conexion.emitir_ya("lsp.mensaje", {"lsp_id": s.id, "mensaje": mensaje}):
                    s.descartados += 1
                    if s.descartados == 1:
                        log.warning("Se descartan mensajes de %s: la app no los recoge", s.nombre)
        except (EOFError, asyncio.IncompleteReadError, ConnectionError, ValueError):
            pass  # el servidor cerró su salida (o una línea enorme): se da por terminado
        finally:
            self._matar(s)
            codigo = await s.proc.wait()
            self._vivos.pop(s.id, None)
            s.conexion.emitir_ya("lsp.terminado", {"lsp_id": s.id, "codigo": codigo})
            log.info("Servidor de lenguaje %s terminado (código %s)", s.nombre, codigo)


def registrar(servidor: "Servidor") -> ModuloLsp:
    modulo = ModuloLsp(servidor)
    modulo.registrar()
    return modulo
