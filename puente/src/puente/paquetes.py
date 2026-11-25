"""Paquetes de lenguajes: estado con ``dpkg-query`` e instalación con ``pkg`` (y npm)."""

import asyncio
import json
import os
import shlex
import signal
from pathlib import Path
from typing import TYPE_CHECKING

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
    # Sugerencias y errores al escribir Python: Ruff (pkg) y Pyright (npm).
    "ayuda-python": ["ruff", "nodejs-lts", "npm"],
}
# Paquetes globales de npm de cada entrada (no son de dpkg).
CATALOGO_NPM: dict[str, list[str]] = {"ayuda-python": ["pyright"]}
# Al quitar solo se quita lo propio: Node pertenece a JavaScript.
QUITAR_PKG: dict[str, list[str]] = {"ayuda-python": ["ruff"]}
REQUERIDOS = {"python"}  # el puente corre sobre Python

# Sin esto dpkg puede detenerse a preguntar por archivos de configuración.
OPCIONES_DPKG = [
    "-o", "Dpkg::Options::=--force-confdef",
    "-o", "Dpkg::Options::=--force-confold",
]
TIEMPO_DPKG = 15.0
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


class ModuloPaquetes:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("paquetes.catalogo", self._catalogo)
        r("paquetes.instalar", self._instalar)
        r("paquetes.quitar", self._quitar)

    async def _consultar(self) -> dict[str, tuple[str, int]]:
        todos = sorted({p for ps in CATALOGO.values() for p in ps})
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

    def _npm_instalados(self) -> dict[str, tuple[str, int]]:
        """paquete npm global -> (versión, KiB) de los que tienen package.json."""
        base = self._servidor.config.dir_node_modules
        hallados: dict[str, tuple[str, int]] = {}
        for nombre in sorted({p for ps in CATALOGO_NPM.values() for p in ps}):
            carpeta = base / nombre
            try:
                datos = json.loads((carpeta / "package.json").read_text(encoding="utf-8"))
            except (OSError, ValueError):
                continue
            version = datos.get("version") if isinstance(datos, dict) else None
            hallados[nombre] = (str(version or ""), _tamano_kib(carpeta))
        return hallados

    async def _catalogo(self, params: dict, conexion: "Conexion") -> dict:
        instalados = await self._consultar()
        npm = await asyncio.to_thread(self._npm_instalados)
        lenguajes = []
        for id_, paquetes in CATALOGO.items():
            globales = CATALOGO_NPM.get(id_, [])
            presentes = [instalados[p] for p in paquetes if p in instalados]
            presentes_npm = [npm[p] for p in globales if p in npm]
            if globales:
                partes = [f"Pyright {npm['pyright'][0]}" if "pyright" in npm else None,
                          f"Ruff {instalados['ruff'][0]}" if "ruff" in instalados else None]
                version = " · ".join(p for p in partes if p) or None
            else:
                primero = instalados.get(paquetes[0])
                version = primero[0] if primero else None
            lenguajes.append(
                {
                    "id": id_,
                    "paquetes": [*paquetes, *globales],
                    "instalado": len(presentes) == len(paquetes) and len(presentes_npm) == len(globales),
                    "version": version,
                    "tamano_kib": sum(kib for _, kib in presentes) + sum(kib for _, kib in presentes_npm),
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

    def _lanzar(self, accion: str, id_: str, conexion: "Conexion") -> dict:
        config = self._servidor.config
        globales = CATALOGO_NPM.get(id_, [])
        if accion == "install":
            comando = shlex.join([config.comando_pkg, accion, "-y", *OPCIONES_DPKG, *CATALOGO[id_]])
            if globales:
                comando += " && " + shlex.join([config.comando_npm, "install", "-g", *globales])
        else:
            comando = shlex.join(
                [config.comando_pkg, accion, "-y", *OPCIONES_DPKG, *QUITAR_PKG.get(id_, CATALOGO[id_])]
            )
            if globales:
                comando = shlex.join([config.comando_npm, "uninstall", "-g", *globales]) + "; " + comando
        sid = self._servidor.sesiones.abrir(
            tipo="proceso",
            comando=comando,
            cwd=Path(os.path.realpath(config.raiz)),
            env_extra={"DEBIAN_FRONTEND": "noninteractive"},
            conexion=conexion,
        )
        return {"sesion_id": sid}

    async def _instalar(self, params: dict, conexion: "Conexion") -> dict:
        return self._lanzar("install", self._lenguaje(params), conexion)

    async def _quitar(self, params: dict, conexion: "Conexion") -> dict:
        id_ = self._lenguaje(params)
        if id_ in REQUERIDOS:
            raise ErrorPuente(
                "REQUERIDO_POR_PUENTE",
                f"{id_.capitalize()} no se puede quitar: el puente lo necesita para funcionar.",
            )
        return self._lanzar("uninstall", id_, conexion)


def _tamano_kib(carpeta: Path) -> int:
    total = 0
    pendientes = [carpeta]
    while pendientes:
        try:
            with os.scandir(pendientes.pop()) as it:
                for entrada in it:
                    try:
                        if entrada.is_dir(follow_symlinks=False):
                            pendientes.append(Path(entrada.path))
                        else:
                            total += entrada.stat(follow_symlinks=False).st_size
                    except OSError:
                        continue
        except OSError:
            continue
    return total // 1024


def registrar(servidor: "Servidor") -> None:
    ModuloPaquetes(servidor).registrar()
