"""Métodos ``archivos.vigilar`` y ``archivos.dejar_de_vigilar``: sondeo de cambios."""

import asyncio
import itertools
import logging
import os
from pathlib import Path
from typing import TYPE_CHECKING

from puente.protocolo import ErrorPuente
from puente.rutas import resolver

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

log = logging.getLogger("puente")

MAX_ENTRADAS = 50_000
INTERVALO_MINIMO = 0.1
IGNORADAS = frozenset(
    {".git", "node_modules", "target", "build", "__pycache__", ".venv", ".gradle"}
)
# Dentro de .git solo se vigilan estos archivos (el panel Git depende de ellos).
GIT_VIGILADOS = ("HEAD", "index")

Instantanea = dict[str, tuple[int, int, bool]]


def _estado(st: os.stat_result, es_carpeta: bool) -> tuple[int, int, bool]:
    # Las carpetas no guardan mtime/tamaño: crear un hijo ya se avisa por el hijo.
    return (0, 0, True) if es_carpeta else (st.st_mtime_ns, st.st_size, False)


def escanear(base: Path, inicio: Path, limite: int = MAX_ENTRADAS) -> tuple[Instantanea, bool]:
    """Recorre ``inicio`` sin seguir enlaces a carpetas.

    Devuelve ``({ruta relativa a base: (mtime_ns, tamaño, es_carpeta)}, truncado)``.
    """
    snap: Instantanea = {}
    pendientes = [inicio]
    while pendientes:
        carpeta = pendientes.pop()
        try:
            with os.scandir(carpeta) as it:
                entradas = list(it)
        except OSError:
            continue
        for entrada in entradas:
            if entrada.name.startswith(".puente-") and entrada.name.endswith(".tmp"):
                continue  # temporal de escritura atómica del propio puente
            try:
                es_carpeta = entrada.is_dir(follow_symlinks=False)
                if es_carpeta and entrada.name in IGNORADAS:
                    if entrada.name == ".git":
                        for nombre in GIT_VIGILADOS:
                            ruta_git = Path(entrada.path) / nombre
                            try:
                                st = os.stat(ruta_git, follow_symlinks=False)
                            except OSError:
                                continue
                            rel = ruta_git.relative_to(base).as_posix()
                            snap[rel] = _estado(st, False)
                    continue
                st = entrada.stat(follow_symlinks=False)
            except OSError:
                continue  # desapareció mientras se recorría
            if len(snap) >= limite:
                return snap, True
            rel = Path(entrada.path).relative_to(base).as_posix()
            snap[rel] = _estado(st, es_carpeta)
            if es_carpeta:
                pendientes.append(Path(entrada.path))
    return snap, False


def diferencias(antes: Instantanea, despues: Instantanea) -> set[str]:
    cambiadas = {r for r, v in despues.items() if antes.get(r) != v}
    cambiadas.update(r for r in antes if r not in despues)
    return cambiadas


def _preparar(raiz: Path, ruta: str) -> tuple[Path, Path, Instantanea, bool]:
    destino = resolver(raiz, ruta)
    try:
        es_carpeta = destino.is_dir()
    except OSError:
        es_carpeta = False
    if not os.path.lexists(destino):
        raise ErrorPuente("NO_EXISTE", f"No existe: {ruta or '/'}.")
    if not es_carpeta:
        raise ErrorPuente("NO_ES_CARPETA", f"No es una carpeta: {ruta or '/'}.")
    base = Path(os.path.realpath(raiz))
    snap, truncado = escanear(base, destino)
    return base, destino, snap, truncado


async def _vigilar(
    conexion: "Conexion",
    vigilancia_id: str,
    base: Path,
    destino: Path,
    intervalo: float,
    snap: Instantanea,
) -> None:
    pendientes: set[str] = set()
    truncado_pendiente = False
    while True:
        await asyncio.sleep(intervalo)
        try:
            nueva, truncado = await asyncio.to_thread(escanear, base, destino)
        except Exception:
            log.exception("Error al vigilar %s", destino)
            continue
        pendientes |= diferencias(snap, nueva)
        truncado_pendiente = truncado_pendiente or truncado
        snap = nueva
        if not pendientes:
            continue
        enviado = await conexion.emitir(
            "archivos.cambio",
            {
                "vigilancia_id": vigilancia_id,
                "rutas": sorted(pendientes),
                "truncado": truncado_pendiente,
            },
        )
        if enviado:  # si la cola está llena, se conservan para el próximo aviso
            pendientes = set()
            truncado_pendiente = False


def registrar(servidor: "Servidor") -> None:
    """Registra ``archivos.vigilar`` y ``archivos.dejar_de_vigilar``."""
    contador = itertools.count(1)
    activas: dict[str, tuple[asyncio.Task, "Conexion"]] = {}

    async def vigilar(params: dict, conexion: "Conexion") -> dict:
        ruta = params["ruta"]
        if not isinstance(ruta, str):
            raise ErrorPuente("PARAMS_INVALIDOS", "«ruta» debe ser un texto.")
        intervalo = params.get("intervalo", 1.0)
        if (
            isinstance(intervalo, bool)
            or not isinstance(intervalo, (int, float))
            or intervalo < INTERVALO_MINIMO
        ):
            raise ErrorPuente(
                "PARAMS_INVALIDOS",
                f"«intervalo» debe ser un número de al menos {INTERVALO_MINIMO} s.",
            )
        base, destino, snap, _ = await asyncio.to_thread(
            _preparar, servidor.config.raiz, ruta
        )
        vigilancia_id = f"v{next(contador)}"
        tarea = asyncio.create_task(
            _vigilar(conexion, vigilancia_id, base, destino, float(intervalo), snap)
        )
        activas[vigilancia_id] = (tarea, conexion)

        def detener() -> None:
            activas.pop(vigilancia_id, None)
            tarea.cancel()

        conexion.al_cerrar.append(detener)
        return {"vigilancia_id": vigilancia_id}

    async def dejar_de_vigilar(params: dict, conexion: "Conexion") -> dict:
        vigilancia_id = params["vigilancia_id"]
        if not isinstance(vigilancia_id, str):
            raise ErrorPuente("PARAMS_INVALIDOS", "«vigilancia_id» debe ser un texto.")
        entrada = activas.pop(vigilancia_id, None)
        if entrada is None or entrada[1] is not conexion:
            if entrada is not None:
                activas[vigilancia_id] = entrada
            raise ErrorPuente("NO_EXISTE", f"No existe la vigilancia {vigilancia_id}.")
        entrada[0].cancel()
        return {}

    servidor.enrutador.registrar("archivos.vigilar", vigilar)
    servidor.enrutador.registrar("archivos.dejar_de_vigilar", dejar_de_vigilar)
