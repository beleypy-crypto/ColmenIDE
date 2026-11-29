"""Métodos ``archivos.buscar``, ``archivos.indice`` y ``archivos.reemplazar``.

Recorren una carpeta del proyecto sin seguir enlaces simbólicos y saltando las
carpetas que no son código del usuario (``vigilante.IGNORADAS``), los archivos
grandes y los binarios.
"""

import asyncio
import os
import re
from collections.abc import Iterator
from pathlib import Path
from typing import TYPE_CHECKING

from puente.archivos import _escribir, _texto, _traducir
from puente.protocolo import ErrorPuente
from puente.rutas import resolver
from puente.vigilante import IGNORADAS

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

TAMANO_MAXIMO = 1024 * 1024
RESULTADOS_POR_DEFECTO = 500
RESULTADOS_TOPE = 2000
INDICE_POR_DEFECTO = 5000
INDICE_TOPE = 20000
LARGO_TEXTO = 200


def _carpeta(raiz: Path, ruta: str) -> Path:
    destino = resolver(raiz, ruta)
    try:
        os.stat(destino)
    except OSError as e:
        raise _traducir(ruta, e) from e
    if not os.path.isdir(destino):
        raise ErrorPuente("NO_ES_CARPETA", f"No es una carpeta: {ruta or '/'}.")
    return destino


def _archivos(raiz: Path, carpeta: Path) -> Iterator[tuple[str, Path]]:
    """(ruta relativa a la raíz, ruta absoluta) de cada archivo normal, en orden."""
    base = os.path.realpath(raiz)
    encontrados: list[tuple[str, Path]] = []
    for actual, carpetas, nombres in os.walk(carpeta, followlinks=False):
        carpetas[:] = [c for c in carpetas if c not in IGNORADAS]
        for nombre in nombres:
            absoluta = os.path.join(actual, nombre)
            if os.path.islink(absoluta) or not os.path.isfile(absoluta):
                continue
            encontrados.append((os.path.relpath(absoluta, base).replace(os.sep, "/"), Path(absoluta)))
    encontrados.sort(key=lambda x: x[0])
    return iter(encontrados)


def _leer_texto(absoluta: Path) -> tuple[str, int] | None:
    """Contenido y ``st_mtime_ns`` si es texto UTF-8 de tamaño razonable; si no, ``None``."""
    try:
        st = os.stat(absoluta)
        if st.st_size > TAMANO_MAXIMO:
            return None
        datos = absoluta.read_bytes()
    except OSError:
        return None
    if b"\x00" in datos[:8192]:
        return None
    try:
        return datos.decode("utf-8"), st.st_mtime_ns
    except UnicodeDecodeError:
        return None


def _patron(params: dict) -> re.Pattern:
    texto = _texto(params, "texto")
    if not texto:
        raise ErrorPuente("PARAMS_INVALIDOS", "Escribe qué quieres buscar.")
    cuerpo = texto if params.get("regex") is True else re.escape(texto)
    if params.get("palabra") is True:
        cuerpo = rf"\b(?:{cuerpo})\b"
    banderas = re.MULTILINE | (0 if params.get("mayusculas") is True else re.IGNORECASE)
    try:
        return re.compile(cuerpo, banderas)
    except re.error as e:
        raise ErrorPuente(
            "PARAMS_INVALIDOS",
            "La expresión regular no es válida. Se usa la sintaxis de Python: grupos con nombre (?P<nombre>…).",
        ) from e


def _limite(params: dict, defecto: int, tope: int) -> int:
    valor = params.get("limite", defecto)
    if not isinstance(valor, int) or isinstance(valor, bool) or valor < 1:
        raise ErrorPuente("PARAMS_INVALIDOS", "«limite» debe ser un entero positivo.")
    return min(valor, tope)


def _utf16(texto: str) -> int:
    return len(texto.encode("utf-16-le")) // 2


def _buscar(raiz: Path, ruta: str, patron: re.Pattern, limite: int) -> dict:
    carpeta = _carpeta(raiz, ruta)
    resultados: list[dict] = []
    for relativa, absoluta in _archivos(raiz, carpeta):
        leido = _leer_texto(absoluta)
        if leido is None:
            continue
        for numero, linea in enumerate(leido[0].split("\n")):
            linea = linea.removesuffix("\r")
            for m in patron.finditer(linea):
                if m.end() == m.start():
                    continue
                if len(resultados) == limite:
                    return {"resultados": resultados, "truncado": True}
                resultados.append(
                    {
                        "ruta": relativa,
                        "linea": numero,
                        "columna": _utf16(linea[: m.start()]),
                        "largo": _utf16(m.group(0)),
                        "texto": linea[:LARGO_TEXTO],
                    }
                )
    return {"resultados": resultados, "truncado": False}


def _indice(raiz: Path, ruta: str, limite: int) -> dict:
    carpeta = _carpeta(raiz, ruta)
    rutas: list[str] = []
    for relativa, _ in _archivos(raiz, carpeta):
        if len(rutas) == limite:
            return {"archivos": rutas, "truncado": True}
        rutas.append(relativa)
    return {"archivos": rutas, "truncado": False}


def _reemplazar_lineas(contenido: str, patron: re.Pattern, reemplazo: str, regex: bool) -> tuple[str, int]:
    """Reemplaza línea a línea (como se busca), sin tocar los saltos de línea ni los ``\r``."""
    cambios = 0

    def sustituto(m: re.Match) -> str:
        nonlocal cambios
        if m.end() == m.start():  # la búsqueda tampoco muestra coincidencias vacías
            return ""
        cambios += 1
        return m.expand(reemplazo) if regex else reemplazo

    lineas = []
    for linea in contenido.split("\n"):
        cuerpo = linea.removesuffix("\r")
        nuevo = patron.sub(sustituto, cuerpo)
        lineas.append(nuevo + linea[len(cuerpo):])
    return "\n".join(lineas), cambios


def _reemplazar(raiz: Path, ruta: str, patron: re.Pattern, reemplazo: str, regex: bool) -> dict:
    carpeta = _carpeta(raiz, ruta)
    # Primero se calcula todo: si el reemplazo no es válido, no se escribe nada.
    cambios: list[tuple[str, str, int, int]] = []
    for relativa, absoluta in _archivos(raiz, carpeta):
        leido = _leer_texto(absoluta)
        if leido is None:
            continue
        try:
            nuevo, n = _reemplazar_lineas(leido[0], patron, reemplazo, regex)
        except (re.error, IndexError) as e:
            raise ErrorPuente(
                "PARAMS_INVALIDOS",
                "El reemplazo no es válido: revisa los grupos (\\1, \\g<nombre>) que usas.",
            ) from e
        if n and nuevo != leido[0]:
            cambios.append((relativa, nuevo, n, leido[1]))
    archivos = []
    for relativa, nuevo, n, modificado in cambios:
        escrito = _escribir(raiz, relativa, nuevo.encode("utf-8"), modificado)
        archivos.append({"ruta": relativa, "cambios": n, "modificado": escrito["modificado"]})
    return {"archivos": archivos, "total": sum(a["cambios"] for a in archivos)}


def registrar(servidor: "Servidor") -> None:
    raiz = servidor.config.raiz

    async def buscar(params: dict, conexion: "Conexion") -> dict:
        ruta = _texto(params, "ruta")
        patron = _patron(params)
        limite = _limite(params, RESULTADOS_POR_DEFECTO, RESULTADOS_TOPE)
        return await asyncio.to_thread(_buscar, raiz, ruta, patron, limite)

    async def indice(params: dict, conexion: "Conexion") -> dict:
        ruta = _texto(params, "ruta")
        limite = _limite(params, INDICE_POR_DEFECTO, INDICE_TOPE)
        return await asyncio.to_thread(_indice, raiz, ruta, limite)

    async def reemplazar(params: dict, conexion: "Conexion") -> dict:
        ruta = _texto(params, "ruta")
        patron = _patron(params)
        reemplazo = _texto(params, "reemplazo")
        return await asyncio.to_thread(_reemplazar, raiz, ruta, patron, reemplazo, params.get("regex") is True)

    servidor.enrutador.registrar("archivos.buscar", buscar)
    servidor.enrutador.registrar("archivos.indice", indice)
    servidor.enrutador.registrar("archivos.reemplazar", reemplazar)
