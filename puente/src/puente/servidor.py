"""Servidor del puente: conexiones WebSocket, enrutado y bloqueo de suspensión."""

import asyncio
import concurrent.futures
import hmac
import json
import logging
import os
import subprocess
import sys
from collections.abc import Callable
from dataclasses import dataclass, field
from pathlib import Path

from puente import VERSION, VERSION_PROTOCOLO, archivos, busqueda, git, lsp, paquetes, vigilante
from puente.sesiones import GestorSesiones
from puente.protocolo import Enrutador
from puente.ws import ConexionWS, aceptar

log = logging.getLogger("puente")


def _shell_por_defecto() -> str:
    prefijo = os.environ.get("PREFIX")
    return f"{prefijo}/bin/bash" if prefijo else "/bin/bash"


@dataclass
class Config:
    token: str
    raiz: Path
    dir_estado: Path
    puerto: int = 48765
    max_mensaje: int = 16 * 1024 * 1024
    max_cola_eventos: int = 1000
    comando_wake_lock: list[str] = field(default_factory=lambda: ["termux-wake-lock"])
    comando_wake_unlock: list[str] = field(
        default_factory=lambda: ["termux-wake-unlock"]
    )
    gracia_lsp: float = 90.0
    # >0: el puente se apaga solo tras estos segundos sin conexiones ni procesos vivos (puente «por demanda»).
    reposo: float = 0.0
    vigilancia_intervalo: float = 1.0
    vigilancia_umbral: float = 5.0
    shell: str = field(default_factory=_shell_por_defecto)
    comando_pkg: str = "pkg"
    comando_dpkg_query: str = "dpkg-query"
    comando_uv: str = "uv"
    # nombre -> argv (None = no instalado). Por defecto: pyrefly y ruff de Termux.
    comandos_lsp: dict[str, list[str] | None] | None = None


def _leer(ruta: Path) -> str | None:
    try:
        return ruta.read_text().strip()
    except OSError:
        return None


def diagnostico_proceso(proc: Path = Path("/proc/self"), raiz_cgroup: Path = Path("/sys/fs/cgroup")) -> str:
    """Cómo ve Android a este proceso: su importancia (oom_adj) y si su grupo está congelado.

    oom_adj 900 o más = «en caché» (aparcado): Android lo congela unos 10 s después. Va al registro
    del puente para saber por qué se queda parado.
    """
    adj = _leer(proc / "oom_score_adj")
    grupo = None
    linea = _leer(proc / "cgroup")
    if linea and "::" in linea:
        grupo = linea.splitlines()[-1].partition("::")[2] or None
    congelado = "?"
    if grupo:
        eventos = _leer(raiz_cgroup / grupo.lstrip("/") / "cgroup.events")
        for fila in (eventos or "").splitlines():
            if fila.startswith("frozen "):
                congelado = "sí" if fila.split()[1] == "1" else "no"
    en_cache = adj is not None and adj.lstrip("-").isdigit() and int(adj) >= 900
    return f"oom_adj={adj or '?'}{' (en caché)' if en_cache else ''} cgroup={grupo or '?'} congelado={congelado}"


TIEMPO_CIERRE = 2.0
TIEMPO_TAREAS = 2.0


async def _cerrar_acotado(ws: ConexionWS, codigo: int = 1000) -> None:
    """Cierra la conexión; si el par no responde, aborta el transporte."""
    try:
        await asyncio.wait_for(ws.cerrar(codigo), TIEMPO_CIERRE)
    except TimeoutError:
        ws.abortar()


class Conexion:
    """Una conexión de la app: cola de salida y ganchos de limpieza."""

    def __init__(self, ws: ConexionWS, max_cola_eventos: int):
        self._ws = ws
        self._max_cola_eventos = max_cola_eventos
        self._salida: asyncio.Queue[tuple[str, str]] = asyncio.Queue()
        self._eventos_pendientes = 0
        self.al_cerrar: list[Callable[[], None]] = []

    def emitir_ya(self, evento: str, params: dict) -> bool:
        """Encola un evento sin ceder el control; False (y se descarta) si la cola está llena."""
        if self._ws.cerrada or self._eventos_pendientes >= self._max_cola_eventos:
            return False
        self._eventos_pendientes += 1
        texto = json.dumps({"evento": evento, "params": params}, ensure_ascii=False)
        self._salida.put_nowait(("evento", texto))
        return True

    async def emitir(self, evento: str, params: dict) -> bool:
        """Encola un evento sin bloquear; False (y se descarta) si la cola está llena."""
        return self.emitir_ya(evento, params)

    def _responder(self, texto: str) -> None:
        # Las respuestas no cuentan para el límite: nunca se descartan.
        self._salida.put_nowait(("respuesta", texto))

    async def _escribir(self) -> None:
        while True:
            tipo, texto = await self._salida.get()
            if tipo == "evento":
                self._eventos_pendientes -= 1
            try:
                await self._ws.enviar(texto)
            except (ConnectionError, OSError):
                return  # conexión perdida: terminar sin ruido
            except Exception:
                # Un mensaje defectuoso no debe matar al escritor.
                log.exception("No se pudo enviar un mensaje; se descarta")

    def _limpiar(self) -> None:
        for gancho in self.al_cerrar:
            try:
                gancho()
            except Exception:
                log.exception("Error al limpiar una conexión")
        self.al_cerrar.clear()


class Servidor:
    def __init__(self, config: Config):
        self.config = config
        self.enrutador = Enrutador()
        self.puerto = 0
        self._servidor: asyncio.Server | None = None
        self._conexiones: set[Conexion] = set()
        self._procesos_vivos = 0
        self._wake_activo = False
        self._detenido = False
        self._vigilante: asyncio.Task | None = None
        self._reposo_tarea: asyncio.Task | None = None
        # Lo llama el puente cuando lleva `config.reposo` segundos sin que nadie lo use (lo pone __main__).
        self.al_reposo: Callable[[], None] = lambda: None
        self._ejecutor: concurrent.futures.ThreadPoolExecutor | None = None
        self.enrutador.registrar("puente.info", self._info)
        archivos.registrar(self)
        busqueda.registrar(self)
        vigilante.registrar(self)
        git.registrar(self)
        paquetes.registrar(self)
        self.lsp = lsp.registrar(self)
        self.sesiones = GestorSesiones(self)
        self.sesiones.registrar()

    async def _info(self, params: dict, conexion: Conexion) -> dict:
        return {
            "version": VERSION,
            "protocolo": VERSION_PROTOCOLO,
            "raiz": str(self.config.raiz),
            "python": sys.version.split()[0],
            "termux": "TERMUX_VERSION" in os.environ,
        }

    async def iniciar(self) -> int:
        self.config.raiz.mkdir(parents=True, exist_ok=True)
        self.config.dir_estado.mkdir(parents=True, exist_ok=True)
        git.crear_askpass(self.config.dir_estado)
        self._servidor = await asyncio.start_server(
            self._atender, "127.0.0.1", self.config.puerto
        )
        self.puerto = self._servidor.sockets[0].getsockname()[1]
        self._vigilante = asyncio.get_running_loop().create_task(self._latido())
        log.info("Proceso del puente: %s", diagnostico_proceso())
        if self.config.reposo > 0:
            self._reposo_tarea = asyncio.get_running_loop().create_task(self._vigilar_reposo())
        return self.puerto

    def ocupado(self) -> bool:
        """Si alguien usa el puente: una conexión, un proceso del usuario o un servidor de lenguaje en marcha."""
        return (
            bool(self._conexiones)
            or self._procesos_vivos > 0
            or self.lsp.hay_vivos()
            # Un clone/push/commit largo sigue aunque la app esté en segundo plano: cortarlo deja el repositorio a medias.
            or bool(git._TAREAS_MUTANTES)
            or any(p.returncode is None for p in git._PROCESOS_MUTANTES)
        )

    async def _vigilar_reposo(self) -> None:
        """Puente «por demanda»: si nadie lo usa durante `reposo` segundos, pide apagarse.

        Un puente que se queda aparcado y congelado por el teléfono es peor que no tener puente: al volver
        la app, arrancar uno nuevo es rápido y limpio. Los procesos del usuario (▶, terminales) lo mantienen vivo.
        """
        reloj = asyncio.get_running_loop().time
        desde: float | None = None
        paso = max(0.05, min(1.0, self.config.reposo / 3))
        while True:
            await asyncio.sleep(paso)
            if self.ocupado():
                desde = None
                continue
            if desde is None:
                desde = reloj()
            elif reloj() - desde >= self.config.reposo:
                log.info("Reposo: nadie usa el puente desde hace %.0f s; se apaga", self.config.reposo)
                # Se deja de aceptar conexiones ya (sin ceder el control): una que llegara entre pedir el apagado y
                # cerrar el socket se aceptaría para cerrarse enseguida y la app creería que el puente está listo.
                if self._servidor is not None:
                    self._servidor.close()
                self.al_reposo()
                return

    async def _latido(self) -> None:
        """Deja escrito en el registro si el bucle se queda parado (el teléfono congeló el proceso o la CPU iba saturada)."""
        intervalo = self.config.vigilancia_intervalo
        reloj = asyncio.get_running_loop().time
        antes = reloj()
        while True:
            await asyncio.sleep(intervalo)
            ahora = reloj()
            parado = ahora - antes - intervalo
            if parado >= self.config.vigilancia_umbral:
                log.warning("El puente estuvo parado %.0f s (el teléfono lo durmió o la CPU iba saturada). %s", parado, diagnostico_proceso())
            antes = ahora

    async def detener(self) -> None:
        if self._servidor is None:
            return
        for tarea in (self._vigilante, self._reposo_tarea):
            if tarea is not None:
                tarea.cancel()
        self._vigilante = self._reposo_tarea = None
        await self.sesiones.cerrar_todas()
        await self.lsp.cerrar_todos()
        await git.terminar_mutantes()
        self._servidor.close()
        for con in list(self._conexiones):
            await _cerrar_acotado(con._ws, 1001)
        try:
            await asyncio.wait_for(self._servidor.wait_closed(), 5)
        except TimeoutError:
            log.warning("Algunas conexiones tardaron en cerrarse")
        self._servidor = None
        # Al parar, el wake lock se suelta (aunque queden conexiones a medio cerrar) y no se vuelve a tomar.
        if self._wake_activo:
            self._wake_activo = False
            self._lanzar(self.config.comando_wake_unlock)
        self._detenido = True
        if self._ejecutor is not None:
            self._ejecutor.shutdown(wait=False)
            self._ejecutor = None

    def _autorizar(self, cabeceras: dict[str, str]) -> bool:
        esperado = f"Bearer {self.config.token}".encode()
        recibido = cabeceras.get("authorization", "").encode("utf-8", "replace")
        return hmac.compare_digest(recibido, esperado)

    async def _atender(
        self, lector: asyncio.StreamReader, escritor: asyncio.StreamWriter
    ) -> None:
        ws = await aceptar(lector, escritor, self._autorizar, self.config.max_mensaje)
        if ws is None:
            return
        con = Conexion(ws, self.config.max_cola_eventos)
        self._conexiones.add(con)
        self._actualizar_wake_lock()
        log.info("Conexión aceptada (%d activas)", len(self._conexiones))
        escritora = asyncio.create_task(con._escribir())
        tareas: set[asyncio.Task] = set()
        try:
            while (texto := await ws.recibir()) is not None:
                tarea = asyncio.create_task(self._despachar(texto, con))
                tareas.add(tarea)
                tarea.add_done_callback(tareas.discard)
        finally:
            self._conexiones.discard(con)
            self._actualizar_wake_lock()
            log.info("Cliente desconectado (%d activas)", len(self._conexiones))
            pendientes = [*tareas, escritora]
            for tarea in pendientes:
                tarea.cancel()
            # Esperar (acotado) a que los manejadores en vuelo terminen antes
            # de ejecutar los ganchos de limpieza.
            await asyncio.wait(pendientes, timeout=TIEMPO_TAREAS)
            con._limpiar()
            await _cerrar_acotado(ws)

    async def _despachar(self, texto: str, con: Conexion) -> None:
        con._responder(await self.enrutador.despachar(texto, con))

    def cambiar_procesos_vivos(self, n: int) -> None:
        """Mantiene el wake lock de Termux mientras haya procesos vivos."""
        self._procesos_vivos = max(0, n)
        self._actualizar_wake_lock()

    def _actualizar_wake_lock(self) -> None:
        """El teléfono no debe dormir el puente mientras haya procesos o alguien conectado.

        Sin el wake lock, Android puede congelar el proceso con la app abierta: los pings no
        se contestan, la conexión se cae y vuelve a abrirse una y otra vez.
        """
        if self._detenido:
            return
        quiere = self._procesos_vivos >= 1 or len(self._conexiones) >= 1
        if quiere == self._wake_activo:
            return
        self._wake_activo = quiere
        self._lanzar(self.config.comando_wake_lock if quiere else self.config.comando_wake_unlock)

    def _lanzar(self, comando: list[str]) -> None:
        # Un solo hilo: lock/unlock se ejecutan en orden y sin bloquear el bucle.
        if self._ejecutor is None:
            self._ejecutor = concurrent.futures.ThreadPoolExecutor(max_workers=1)
        self._ejecutor.submit(_ejecutar_comando, comando)


def _ejecutar_comando(comando: list[str]) -> None:
    try:
        r = subprocess.run(
            comando,
            stdin=subprocess.DEVNULL,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=30,
            check=False,
            start_new_session=True,
        )
        log.info("Wake lock: %s terminó con el código %s", os.path.basename(comando[0]), getattr(r, "returncode", "?"))
    except FileNotFoundError:
        pass
    except subprocess.TimeoutExpired:
        log.warning("El comando %s tardó demasiado", comando[0])
    except OSError as e:
        log.warning("No se pudo ejecutar %s: %s", comando[0], e)
