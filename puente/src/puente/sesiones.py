"""Sesiones del puente: terminales y procesos con PTY real.

Las sesiones pertenecen al puente, no a la conexión: al desconectarse la app
solo se desengancha la conexión y los procesos siguen vivos.
"""

import asyncio
import base64
import codecs
import fcntl
import logging
import os
import pty
import re
import secrets
import signal
import struct
import termios
import threading
import time
import warnings
from pathlib import Path
from typing import TYPE_CHECKING

from puente.protocolo import ErrorPuente
from puente.rutas import resolver

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

log = logging.getLogger("puente")

CAPACIDAD_HISTORIAL = 256 * 1024
MAX_SESIONES = 20
LECTURA_MAXIMA = 64 * 1024
TIEMPO_TERM = 2.0
REINTENTO_DESINCRONIZADA = 0.1
SENALES = {"INT": signal.SIGINT, "TERM": signal.SIGTERM, "KILL": signal.SIGKILL}
ENTORNO_UV = {"UV_PYTHON_DOWNLOADS": "never", "UV_PYTHON_PREFERENCE": "only-system"}
ACTIVAR_VENV = Path(".venv") / "bin" / "activate"

_ANSI = re.compile(
    r"\x1b\[[0-?]*[ -/]*[@-~]"  # CSI
    r"|\x1b\][^\x07\x1b]*(?:\x07|\x1b\\)"  # OSC
    r"|\x1b[()*+][0-9A-Za-z]"  # designación de juego de caracteres
    r"|\x1b[0-9=>@-Z\\-_]"  # otras secuencias de un carácter
)
_URL = re.compile(
    r"https?://(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1\]):(\d{2,5})"
)
_COLA_URL = 512
_MAX_ESC_INCOMPLETA = 64


class Historial:
    """Conserva los últimos ``capacidad`` bytes de salida."""

    def __init__(self, capacidad: int = CAPACIDAD_HISTORIAL):
        self._capacidad = capacidad
        self._datos = bytearray()

    def agregar(self, datos: bytes) -> None:
        self._datos += datos
        exceso = len(self._datos) - self._capacidad
        if exceso > 0:
            del self._datos[:exceso]

    def contenido(self) -> bytes:
        return bytes(self._datos)


class DetectorUrls:
    """Detecta URL locales en la salida (sin ANSI), una vez por URL distinta."""

    def __init__(self) -> None:
        self._decodificador = codecs.getincrementaldecoder("utf-8")(errors="replace")
        self._cola = ""  # texto crudo (con ANSI) de los últimos caracteres
        self._vistas: set[str] = set()

    def alimentar(self, datos: bytes) -> list[str]:
        crudo = self._cola + self._decodificador.decode(datos)
        self._cola = crudo[-_COLA_URL:]
        # Un puerto pegado al final del texto puede continuar en el trozo
        # siguiente: se aplaza (la cola lo conserva).
        return self._buscar(crudo, aplazar_final=True)

    def terminar(self) -> list[str]:
        return self._buscar(self._cola, aplazar_final=False)

    def _buscar(self, crudo: str, aplazar_final: bool) -> list[str]:
        texto = _ANSI.sub("", crudo)
        # Una secuencia incompleta solo puede estar al final: se retiene.
        incompleto = texto.find("\x1b")
        if incompleto >= 0:
            if len(texto) - incompleto <= _MAX_ESC_INCOMPLETA:
                texto = texto[:incompleto]
            else:
                texto = texto.replace("\x1b", "")
        nuevas = []
        for m in _URL.finditer(texto):
            if aplazar_final and m.end() == len(texto):
                continue
            url = f"http://127.0.0.1:{m.group(1)}/"
            if url not in self._vistas:
                self._vistas.add(url)
                nuevas.append(url)
        return nuevas


class Sesion:
    def __init__(self, sesion_id: str, tipo: str, comando: str | None, cwd: Path):
        self.id = sesion_id
        self.tipo = tipo
        self.comando = comando
        self.cwd = cwd
        self.creada = int(time.time() * 1000)
        self.pid = 0
        self.fd = -1
        self.viva = True
        self.codigo_salida: int | None = None
        self.historial = Historial()
        self.detector = DetectorUrls()
        self.urls: list[str] = []
        self.miembros_vistos: set[int] = set()
        self.conexiones: set["Conexion"] = set()
        self.desincronizadas: dict["Conexion", asyncio.Task] = {}
        self.terminada = asyncio.Event()
        self.pendiente_escritura = bytearray()
        self.escribiendo = False


def _tarea_fondo(tareas: set[asyncio.Task], corrutina) -> asyncio.Task:
    tarea = asyncio.get_running_loop().create_task(corrutina)
    tareas.add(tarea)
    tarea.add_done_callback(tareas.discard)
    return tarea


def _entero(params: dict, nombre: str, defecto: int) -> int:
    valor = params.get(nombre, defecto)
    if isinstance(valor, bool) or not isinstance(valor, int) or not 1 <= valor <= 10000:
        raise ErrorPuente("PARAMS_INVALIDOS", f"«{nombre}» debe ser un entero entre 1 y 10000.")
    return valor


def _texto(params: dict, nombre: str) -> str:
    valor = params[nombre]
    if not isinstance(valor, str):
        raise ErrorPuente("PARAMS_INVALIDOS", f"«{nombre}» debe ser un texto.")
    return valor


class GestorSesiones:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor
        self._sesiones: dict[str, Sesion] = {}
        self._ganchos: set["Conexion"] = set()
        self._tareas: set[asyncio.Task] = set()

    # --- API para otros módulos -------------------------------------------

    def abrir(
        self,
        tipo: str,
        comando: str | None,
        cwd: Path,
        columnas: int = 80,
        filas: int = 24,
        env_extra: dict[str, str] | None = None,
        conexion: "Conexion | None" = None,
        activar_venv: bool = False,
    ) -> str:
        """Lanza la sesión y devuelve su id; ``conexion`` queda enganchada desde el primer byte."""
        if tipo not in ("terminal", "proceso"):
            raise ErrorPuente("PARAMS_INVALIDOS", "«tipo» debe ser «terminal» o «proceso».")
        if tipo == "proceso" and not comando:
            raise ErrorPuente("PARAMS_INVALIDOS", "Falta «comando» para un proceso.")
        self._hacer_sitio()
        shell = self._servidor.config.shell
        argv = [shell, "-l"] if tipo == "terminal" else [shell, "-lc", comando]
        entorno = {**os.environ, "TERM": "xterm-256color", "COLORTERM": "truecolor"}
        # En Android uv solo puede usar el Python de Termux (no hay Python gestionado).
        for nombre, valor in ENTORNO_UV.items():
            entorno.setdefault(nombre, valor)
        entorno.update(env_extra or {})
        sesion = Sesion(secrets.token_hex(8), tipo, comando if tipo == "proceso" else None, cwd)
        if conexion is not None:
            self._enganchar(sesion, conexion)
        self._lanzar(sesion, argv, entorno, columnas, filas)
        self._sesiones[sesion.id] = sesion
        if activar_venv and tipo == "terminal" and (cwd / ACTIVAR_VENV).is_file():
            # Como hace VS Code: la orden queda a la vista y luego se puede usar «deactivate».
            self._escribir(sesion, f"source {ACTIVAR_VENV.as_posix()}\n".encode())
        loop = asyncio.get_running_loop()
        loop.add_reader(sesion.fd, self._leer, sesion)
        threading.Thread(
            target=self._esperar_proceso, args=(sesion, loop), daemon=True, name=f"waitpid-{sesion.pid}"
        ).start()
        self._avisar_vivas()
        return sesion.id

    async def cerrar_todas(self) -> None:
        """TERM a todas las sesiones vivas, KILL a los 2 s, y libera los descriptores."""
        sesiones = list(self._sesiones.values())
        await asyncio.gather(*(self._terminar(s) for s in sesiones))
        for s in sesiones:
            self._olvidar(s)
        for tarea in list(self._tareas):
            tarea.cancel()

    # --- Proceso ------------------------------------------------------------

    def _lanzar(self, s: Sesion, argv: list[str], entorno: dict, columnas: int, filas: int) -> None:
        with warnings.catch_warnings():
            # El proceso tiene hilos auxiliares; el hijo solo hace chdir y exec.
            warnings.simplefilter("ignore", DeprecationWarning)
            pid, fd = pty.fork()
        if pid == 0:  # hijo: líder de sesión con el PTY como terminal de control
            try:
                fcntl.ioctl(0, termios.TIOCSWINSZ, struct.pack("HHHH", filas, columnas, 0, 0))
                for senal in (signal.SIGPIPE, signal.SIGXFSZ):
                    signal.signal(senal, signal.SIG_DFL)  # Python las ignora y exec las hereda
                os.chdir(s.cwd)
                os.execvpe(argv[0], argv, entorno)
            except BaseException as e:
                try:
                    os.write(2, f"No se pudo iniciar la sesión: {e}\n".encode())
                except BaseException:
                    pass
            finally:
                os._exit(127)
        os.set_inheritable(fd, False)  # que otras sesiones no hereden este maestro
        s.pid, s.fd = pid, fd
        os.set_blocking(fd, False)

    def _esperar_proceso(self, s: Sesion, loop: asyncio.AbstractEventLoop) -> None:
        try:
            _, estado = os.waitpid(s.pid, 0)
            codigo = (
                128 + os.WTERMSIG(estado) if os.WIFSIGNALED(estado) else os.WEXITSTATUS(estado)
            )
        except ChildProcessError:
            codigo = 0
        try:
            loop.call_soon_threadsafe(self._finalizar, s, codigo)
        except RuntimeError:  # el bucle ya se cerró
            pass

    def _finalizar(self, s: Sesion, codigo: int) -> None:
        s.miembros_vistos.update(self._miembros(s.pid))
        self._leer(s, hasta_agotar=True)  # salida que quedó en el búfer del PTY
        loop = asyncio.get_running_loop()
        loop.remove_reader(s.fd)
        if s.escribiendo:
            loop.remove_writer(s.fd)
        try:
            os.close(s.fd)
        except OSError:
            pass
        s.viva = False
        s.codigo_salida = codigo
        self._urls_nuevas(s, s.detector.terminar())
        self._avisar_vivas()
        self._emitir(s, "sesion.terminada", {"sesion_id": s.id, "codigo_salida": codigo})
        s.terminada.set()

    def _urls_nuevas(self, s: Sesion, urls: list[str]) -> None:
        for url in urls:
            s.urls.append(url)
            self._emitir(s, "sesion.url", {"sesion_id": s.id, "url": url})

    def _avisar_vivas(self) -> None:
        self._servidor.cambiar_procesos_vivos(sum(1 for s in self._sesiones.values() if s.viva))

    def _senalar(self, s: Sesion, senal: signal.Signals) -> None:
        if not s.viva:
            return
        try:
            os.killpg(s.pid, senal)
        except ProcessLookupError:
            pass

    @staticmethod
    def _miembros(lider: int) -> list[int]:
        """Procesos vivos cuya sesión (sid) es la del líder: incluye los trabajos
        en segundo plano, que tienen su propio grupo de procesos."""
        pids = []
        for nombre in os.listdir("/proc"):
            if not nombre.isdigit():
                continue
            try:
                with open(f"/proc/{nombre}/stat") as f:
                    campos = f.read().rsplit(")", 1)[1].split()
            except (OSError, IndexError):
                continue
            if campos[0] != "Z" and int(campos[3]) == lider:
                pids.append(int(nombre))
        return pids

    def _supervivientes(self, s: Sesion) -> list[int]:
        """Miembros vivos de la sesión. Con el líder ya recogido su pid puede haberse
        reutilizado: solo se consideran los pids vistos mientras vivía."""
        if s.viva:
            pids = self._miembros(s.pid)
            s.miembros_vistos.update(pids)
            return pids
        return [p for p in s.miembros_vistos if self._sid_de(p) == s.pid]

    @staticmethod
    def _sid_de(pid: int) -> int | None:
        try:
            with open(f"/proc/{pid}/stat") as f:
                campos = f.read().rsplit(")", 1)[1].split()
            return int(campos[3]) if campos[0] != "Z" else None
        except (OSError, IndexError):
            return None

    @staticmethod
    def _matar(pids: list[int], senal: signal.Signals) -> None:
        for pid in pids:
            try:
                os.kill(pid, senal)
            except OSError:
                pass

    async def _terminar(self, s: Sesion) -> None:
        """TERM a toda la sesión del líder; KILL a los 2 s a lo que siga vivo."""
        self._matar(self._supervivientes(s), signal.SIGTERM)
        self._senalar(s, signal.SIGTERM)
        limite = asyncio.get_running_loop().time() + TIEMPO_TERM
        while asyncio.get_running_loop().time() < limite:
            if s.terminada.is_set() and not self._supervivientes(s):
                return
            await asyncio.sleep(0.05)
        self._matar(self._supervivientes(s), signal.SIGKILL)
        self._senalar(s, signal.SIGKILL)
        try:
            await asyncio.wait_for(s.terminada.wait(), TIEMPO_TERM)
        except TimeoutError:
            log.warning("La sesión %s no terminó tras KILL", s.id)

    def _hacer_sitio(self) -> None:
        if len(self._sesiones) < MAX_SESIONES:
            return
        for s in list(self._sesiones.values()):  # insertadas por orden de creación
            if not s.viva:
                self._olvidar(s)
                return
        raise ErrorPuente(
            "DEMASIADAS_SESIONES", f"Ya hay {MAX_SESIONES} sesiones vivas; cierra alguna."
        )

    # --- Salida -------------------------------------------------------------

    def _leer(self, s: Sesion, hasta_agotar: bool = False) -> None:
        loop = asyncio.get_running_loop()
        while True:
            try:
                datos = os.read(s.fd, LECTURA_MAXIMA)
            except BlockingIOError:
                return
            except OSError:  # EIO: el último descriptor esclavo se cerró
                datos = b""
            if not datos:
                if s.viva:
                    loop.remove_reader(s.fd)  # EOF: el código llega por waitpid
                return
            s.historial.agregar(datos)
            self._emitir(
                s, "sesion.salida", {"sesion_id": s.id, "datos_b64": base64.b64encode(datos).decode()}
            )
            self._urls_nuevas(s, s.detector.alimentar(datos))
            if not hasta_agotar:
                return

    def _emitir(self, s: Sesion, evento: str, params: dict) -> None:
        # Síncrono con el añadido al historial: ``adjuntar`` nunca ve un trozo
        # en la instantánea y luego otra vez como evento.
        for con in list(s.conexiones):
            if not con.emitir_ya(evento, params):
                self._marcar_desincronizada(s, con)

    def _marcar_desincronizada(self, s: Sesion, con: "Conexion") -> None:
        if con in s.desincronizadas:
            return
        s.desincronizadas[con] = _tarea_fondo(self._tareas, self._avisar_desincronizada(s, con))

    async def _avisar_desincronizada(self, s: Sesion, con: "Conexion") -> None:
        """Reintenta sin bloquear hasta que la cola admita el aviso; se detiene si la
        conexión se desengancha o la sesión deja de estar registrada."""
        try:
            while con in s.conexiones and self._sesiones.get(s.id) is s:
                if con.emitir_ya("sesion.desincronizada", {"sesion_id": s.id}):
                    break
                await asyncio.sleep(REINTENTO_DESINCRONIZADA)
        finally:
            s.desincronizadas.pop(con, None)

    def _olvidar(self, s: Sesion) -> None:
        """Quita la sesión de la lista y cancela sus avisos pendientes."""
        self._sesiones.pop(s.id, None)
        for tarea in list(s.desincronizadas.values()):
            tarea.cancel()
        s.desincronizadas.clear()
        s.conexiones.clear()

    # --- Conexiones ---------------------------------------------------------

    def _enganchar(self, s: Sesion, con: "Conexion") -> None:
        s.conexiones.add(con)
        if con not in self._ganchos:
            self._ganchos.add(con)
            con.al_cerrar.append(lambda: self._desenganchar(con))

    def _desenganchar(self, con: "Conexion") -> None:
        self._ganchos.discard(con)
        for s in self._sesiones.values():
            s.conexiones.discard(con)
            tarea = s.desincronizadas.pop(con, None)
            if tarea is not None:
                tarea.cancel()

    # --- Escritura ----------------------------------------------------------

    def _escribir(self, s: Sesion, datos: bytes) -> None:
        if not s.viva:
            return
        s.pendiente_escritura += datos
        self._vaciar(s)

    def _vaciar(self, s: Sesion) -> None:
        loop = asyncio.get_running_loop()
        while s.pendiente_escritura and s.viva:
            try:
                n = os.write(s.fd, s.pendiente_escritura)
            except BlockingIOError:
                if not s.escribiendo:
                    s.escribiendo = True
                    loop.add_writer(s.fd, self._vaciar, s)
                return
            except OSError:
                s.pendiente_escritura.clear()
                break
            del s.pendiente_escritura[:n]
        if s.escribiendo:
            s.escribiendo = False
            loop.remove_writer(s.fd)

    # --- Métodos del protocolo ----------------------------------------------

    def _obtener(self, params: dict) -> Sesion:
        sid = _texto(params, "sesion_id")
        s = self._sesiones.get(sid)
        if s is None:
            raise ErrorPuente("SESION_NO_EXISTE", f"No existe la sesión «{sid}».")
        return s

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("sesiones.abrir", self._m_abrir)
        r("sesiones.adjuntar", self._m_adjuntar)
        r("sesiones.escribir", self._m_escribir)
        r("sesiones.redimensionar", self._m_redimensionar)
        r("sesiones.senal", self._m_senal)
        r("sesiones.cerrar", self._m_cerrar)
        r("sesiones.listar", self._m_listar)

    async def _m_abrir(self, params: dict, conexion: "Conexion") -> dict:
        tipo = params["tipo"]
        comando = params.get("comando")
        if tipo not in ("terminal", "proceso"):
            raise ErrorPuente("PARAMS_INVALIDOS", "«tipo» debe ser «terminal» o «proceso».")
        if comando is not None and not isinstance(comando, str):
            raise ErrorPuente("PARAMS_INVALIDOS", "«comando» debe ser un texto.")
        columnas = _entero(params, "columnas", 80)
        filas = _entero(params, "filas", 24)
        cwd = resolver(self._servidor.config.raiz, _texto({"cwd": params.get("cwd", "")}, "cwd"))
        if not cwd.exists():
            raise ErrorPuente("NO_EXISTE", "La carpeta de trabajo no existe.")
        if not cwd.is_dir():
            raise ErrorPuente("NO_ES_CARPETA", "La ruta de trabajo no es una carpeta.")
        activar_venv = params.get("activar_venv", False)
        if not isinstance(activar_venv, bool):
            raise ErrorPuente("PARAMS_INVALIDOS", "«activar_venv» debe ser verdadero o falso.")
        sid = self.abrir(tipo, comando, cwd, columnas, filas, conexion=conexion, activar_venv=activar_venv)
        return {"sesion_id": sid}

    async def _m_adjuntar(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params)
        self._enganchar(s, conexion)
        tarea = s.desincronizadas.pop(conexion, None)  # la app se resincroniza ahora
        if tarea is not None:
            tarea.cancel()
        return {
            "historial_b64": base64.b64encode(s.historial.contenido()).decode(),
            "viva": s.viva,
            "codigo_salida": s.codigo_salida,
            "urls": list(s.urls),
        }

    async def _m_escribir(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params)
        try:
            datos = base64.b64decode(_texto(params, "datos_b64"), validate=True)
        except ValueError:
            raise ErrorPuente("PARAMS_INVALIDOS", "«datos_b64» no es base64 válido.") from None
        self._escribir(s, datos)
        return {}

    async def _m_redimensionar(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params)
        columnas = _entero({"columnas": params["columnas"]}, "columnas", 80)
        filas = _entero({"filas": params["filas"]}, "filas", 24)
        if s.viva:
            fcntl.ioctl(s.fd, termios.TIOCSWINSZ, struct.pack("HHHH", filas, columnas, 0, 0))
        return {}

    async def _m_senal(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params)
        nombre = _texto(params, "senal")
        if nombre not in SENALES:
            raise ErrorPuente("PARAMS_INVALIDOS", "«senal» debe ser INT, TERM o KILL.")
        self._senalar(s, SENALES[nombre])
        return {}

    async def _m_cerrar(self, params: dict, conexion: "Conexion") -> dict:
        s = self._obtener(params)
        await self._terminar(s)
        self._olvidar(s)
        return {}

    async def _m_listar(self, params: dict, conexion: "Conexion") -> dict:
        raiz = Path(os.path.realpath(self._servidor.config.raiz))
        lista = []
        for s in self._sesiones.values():
            try:
                cwd = s.cwd.relative_to(raiz).as_posix()
                cwd = "" if cwd == "." else cwd
            except ValueError:
                cwd = str(s.cwd)
            lista.append(
                {
                    "sesion_id": s.id,
                    "tipo": s.tipo,
                    "comando": s.comando,
                    "cwd": cwd,
                    "viva": s.viva,
                    "codigo_salida": s.codigo_salida,
                    "creada": s.creada,
                    "urls": list(s.urls),
                }
            )
        return {"sesiones": lista}
