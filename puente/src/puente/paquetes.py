"""Paquetes de lenguajes: estado con ``dpkg-query`` e instalación con ``pkg``."""

import asyncio
import json
import os
import shlex
import shutil
import signal
from pathlib import Path
from typing import TYPE_CHECKING

from puente.lsp import ruta_pyright
from puente.protocolo import ErrorPuente

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

CATALOGO: dict[str, list[str]] = {
    "python": ["python", "uv"],
    # Desde nodejs-lts 24.13 npm es un paquete aparte.
    "javascript": ["nodejs-lts", "npm"],
    "java": ["openjdk-21", "maven", "gradle"],
    "cpp": ["clang", "cmake", "make"],
    "rust": ["rust"],
}

# Complementos de cada lenguaje para el editor. «pkg»: paquetes de Termux; Pyright va con
# uv (la rueda de PyPI trae Pyright entero) y solo necesita Node, sin npm.
COMPLEMENTOS: dict[str, dict] = {
    # Se fija la versión probada: una rueda nueva podría cambiar su estructura o su comportamiento.
    "pyright": {"lenguaje": "python", "uv": "pyright", "version": "1.1.414", "requiere": ["nodejs-lts"]},
    "ruff": {"lenguaje": "python", "pkg": ["ruff"]},
    "pyrefly": {"lenguaje": "python", "pkg": ["pyrefly"]},
}
REQUERIDOS = {"python"}  # el puente corre sobre Python

# Sin esto dpkg puede detenerse a preguntar por archivos de configuración.
OPCIONES_DPKG = [
    "-o", "Dpkg::Options::=--force-confdef",
    "-o", "Dpkg::Options::=--force-confold",
]
TIEMPO_DPKG = 15.0
TIEMPO_COMPROBACION = 10.0
FORMATO_DPKG = "${Package}\t${db:Status-Status}\t${Version}\t${Installed-Size}\n"


def _parsear(salida: str) -> dict[str, tuple[str, int]]:
    """paquete -> (versión, KiB) solo de los instalados; ignora líneas mal formadas."""
    instalados: dict[str, tuple[str, int]] = {}
    for linea in salida.splitlines():
        campos = linea.split("\t")
        if len(campos) != 4:
            continue
        nombre, estado, version, tamano = campos
        if estado.strip() not in ("installed", "install ok installed"):
            continue
        try:
            kib = int(tamano.strip() or 0)
        except ValueError:
            kib = 0
        instalados[nombre.strip()] = (version.strip(), kib)
    return instalados


def _estado_complemento(cid: str, c: dict, instalados: dict[str, tuple[str, int]]) -> dict:
    """Si el complemento está instalado y su versión (Pyright: ``dist/package.json``)."""
    if "uv" in c:
        js = ruta_pyright()
        version = None
        if js is not None:
            try:
                version = json.loads((js.parent / "package.json").read_text()).get("version")
            except (OSError, ValueError):
                version = None
        return {"id": cid, "instalado": js is not None and shutil.which("node") is not None, "version": version}
    paquetes = c["pkg"]
    primero = instalados.get(paquetes[0])
    return {"id": cid, "instalado": all(p in instalados for p in paquetes), "version": primero[0] if primero else None}


class ModuloPaquetes:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("paquetes.catalogo", self._catalogo)
        r("paquetes.instalar", self._instalar)
        r("paquetes.quitar", self._quitar)
        r("paquetes.diagnostico", self._diagnostico)

    async def _consultar(self) -> dict[str, tuple[str, int]]:
        todos = sorted(
            {p for ps in CATALOGO.values() for p in ps} | {p for c in COMPLEMENTOS.values() for p in c.get("pkg", [])}
        )
        comando = self._servidor.config.comando_dpkg_query
        try:
            proc = await asyncio.create_subprocess_exec(
                comando, "-W", "-f", FORMATO_DPKG, *todos,
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.DEVNULL,
                start_new_session=True,
            )
        except OSError as e:
            raise ErrorPuente("INTERNO", f"No se pudo ejecutar {comando}: {e.strerror or e}.")
        try:
            # El código de salida 1 es normal cuando falta algún paquete.
            salida, _ = await asyncio.wait_for(proc.communicate(), TIEMPO_DPKG)
        except TimeoutError:
            await self._matar(proc)
            raise ErrorPuente("INTERNO", "La consulta de paquetes tardó demasiado.")
        except BaseException:
            await self._matar(proc)
            raise
        return _parsear(salida.decode("utf-8", "replace"))

    @staticmethod
    async def _matar(proc: asyncio.subprocess.Process) -> None:
        """Mata el grupo del proceso (sus hijos podrían retener la tubería) y lo recoge."""
        if proc.returncode is None:
            try:
                os.killpg(proc.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
        await proc.communicate()

    async def _catalogo(self, params: dict, conexion: "Conexion") -> dict:
        instalados = await self._consultar()
        lenguajes = []
        for id_, paquetes in CATALOGO.items():
            presentes = [instalados[p] for p in paquetes if p in instalados]
            primero = instalados.get(paquetes[0])
            lenguajes.append(
                {
                    "id": id_,
                    "paquetes": list(paquetes),
                    "instalado": len(presentes) == len(paquetes),
                    "version": primero[0] if primero else None,
                    "tamano_kib": sum(kib for _, kib in presentes),
                    "complementos": [
                        _estado_complemento(cid, c, instalados)
                        for cid, c in COMPLEMENTOS.items()
                        if c["lenguaje"] == id_
                    ],
                }
            )
        return {"lenguajes": lenguajes}

    @staticmethod
    def _lenguaje(params: dict) -> str:
        id_ = params["lenguaje"]
        if not isinstance(id_, str):
            raise TypeError("lenguaje")
        if id_ not in CATALOGO:
            raise ErrorPuente("LENGUAJE_DESCONOCIDO", f"Lenguaje desconocido: {id_}.")
        return id_

    async def _version(self, argv: list[str]) -> tuple[bool, str]:
        """Ejecuta un programa de comprobación (con tope de tiempo) y devuelve (ok, primera línea)."""
        try:
            proc = await asyncio.create_subprocess_exec(
                *argv,
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.STDOUT,
                start_new_session=True,
            )
        except OSError as e:
            return False, f"No se pudo ejecutar {os.path.basename(argv[0])}: {e.strerror or e}."
        try:
            salida, _ = await asyncio.wait_for(proc.communicate(), TIEMPO_COMPROBACION)
        except TimeoutError:
            await self._matar(proc)
            return False, f"{os.path.basename(argv[0])} tardó más de {TIEMPO_COMPROBACION:.0f} s en contestar."
        except BaseException:
            await self._matar(proc)
            raise
        texto = salida.decode("utf-8", "replace").strip()
        linea = next((x.strip() for x in texto.splitlines() if x.strip()), "")
        if proc.returncode != 0:
            return False, linea or f"Terminó con el código {proc.returncode}."
        return True, linea or "Instalado."

    async def _diagnostico(self, params: dict, conexion: "Conexion") -> dict:
        """Qué hace falta para la ayuda de Python y si cada pieza responde (Node, uv, Pyright, Ruff, Pyrefly)."""
        node = shutil.which("node")
        js = ruta_pyright()
        uv = self._servidor.config.comando_uv
        uv_ruta = shutil.which(uv)

        async def comprobar(id_: str, nombre: str, argv: list[str] | None, falta: str) -> dict:
            if argv is None:
                return {"id": id_, "nombre": nombre, "ok": False, "detalle": falta}
            ok, detalle = await self._version(argv)
            return {"id": id_, "nombre": nombre, "ok": ok, "detalle": detalle}

        if js is None:
            pyright = comprobar("pyright", "Pyright", None, "No está instalado: uv tool install pyright (o Ajustes → Lenguajes → Python)")
        elif node is None:
            pyright = comprobar("pyright", "Pyright", None, "Está instalado, pero necesita Node para funcionar: pkg install nodejs-lts")
        else:
            pyright = comprobar("pyright", "Pyright", [node, str(js.parent / "index.js"), "--version"], "")
        ruff = shutil.which("ruff")
        pyrefly = shutil.which("pyrefly")
        # A la vez: cada una tiene su tope, así que en el peor caso son ~10 s (la app espera 30), no 50.
        resultados = await asyncio.gather(
            comprobar("node", "Node", [node, "--version"] if node else None, "No está instalado: pkg install nodejs-lts"),
            comprobar("uv", "uv", [uv_ruta, "--version"] if uv_ruta else None, "No está instalado: pkg install uv"),
            pyright,
            comprobar("ruff", "Ruff", [ruff, "--version"] if ruff else None, "No está instalado: pkg install ruff"),
            comprobar("pyrefly", "Pyrefly", [pyrefly, "--version"] if pyrefly else None, "No está instalado: pkg install pyrefly"),
        )
        return {"comprobaciones": list(resultados)}

    @staticmethod
    def _complemento(params: dict) -> str:
        id_ = params["complemento"]
        if not isinstance(id_, str):
            raise TypeError("complemento")
        if id_ not in COMPLEMENTOS:
            raise ErrorPuente("COMPLEMENTO_DESCONOCIDO", f"Complemento desconocido: {id_}.")
        return id_

    def _pkg(self, accion: str, paquetes: list[str]) -> str:
        return shlex.join([self._servidor.config.comando_pkg, accion, "-y", *OPCIONES_DPKG, *paquetes])

    def _comando_complemento(self, accion: str, id_: str) -> str:
        c = COMPLEMENTOS[id_]
        if "uv" not in c:
            return self._pkg(accion, c["pkg"])
        uv = self._servidor.config.comando_uv
        if accion == "install":
            return self._pkg("install", c["requiere"]) + " && " + shlex.join([uv, "tool", "install", "--force", f'{c["uv"]}=={c["version"]}'])
        return shlex.join([uv, "tool", "uninstall", c["uv"]])

    def _lanzar(self, comando: str, conexion: "Conexion") -> dict:
        config = self._servidor.config
        sid = self._servidor.sesiones.abrir(
            tipo="proceso",
            comando=comando,
            cwd=Path(os.path.realpath(config.raiz)),
            env_extra={"DEBIAN_FRONTEND": "noninteractive"},
            conexion=conexion,
        )
        return {"sesion_id": sid}

    async def _instalar(self, params: dict, conexion: "Conexion") -> dict:
        if "complemento" in params:
            return self._lanzar(self._comando_complemento("install", self._complemento(params)), conexion)
        return self._lanzar(self._pkg("install", CATALOGO[self._lenguaje(params)]), conexion)

    async def _quitar(self, params: dict, conexion: "Conexion") -> dict:
        if "complemento" in params:
            return self._lanzar(self._comando_complemento("uninstall", self._complemento(params)), conexion)
        id_ = self._lenguaje(params)
        if id_ in REQUERIDOS:
            raise ErrorPuente(
                "REQUERIDO_POR_PUENTE",
                f"{id_.capitalize()} no se puede quitar: el puente lo necesita para funcionar.",
            )
        return self._lanzar(self._pkg("uninstall", CATALOGO[id_]), conexion)


def registrar(servidor: "Servidor") -> None:
    ModuloPaquetes(servidor).registrar()
