"""Métodos ``archivos.*``: listar, leer, escribir, crear, renombrar y borrar."""

import asyncio
import base64
import binascii
import errno
import os
import secrets
import shutil
from collections.abc import Callable
from pathlib import Path
from typing import TYPE_CHECKING, Any

from puente.protocolo import ErrorPuente
from puente.rutas import resolver

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

LIMITE_LECTURA = 8 * 1024 * 1024


def _texto(params: dict, nombre: str) -> str:
    valor = params[nombre]
    if not isinstance(valor, str):
        raise ErrorPuente("PARAMS_INVALIDOS", f"«{nombre}» debe ser un texto.")
    return valor


def _traducir(ruta: str, e: OSError) -> ErrorPuente:
    if isinstance(e, FileNotFoundError):
        return ErrorPuente("NO_EXISTE", f"No existe: {ruta or '/'}.")
    if isinstance(e, FileExistsError):
        return ErrorPuente("YA_EXISTE", f"Ya existe: {ruta}.")
    if isinstance(e, IsADirectoryError):
        return ErrorPuente("ES_CARPETA", f"Es una carpeta: {ruta or '/'}.")
    if isinstance(e, NotADirectoryError):
        return ErrorPuente("NO_ES_CARPETA", f"No es una carpeta: {ruta or '/'}.")
    if e.errno in (errno.ENOSPC, errno.EDQUOT):
        return ErrorPuente("INTERNO", "No queda espacio en el almacenamiento del teléfono.")
    if e.errno in (errno.EACCES, errno.EPERM):
        return ErrorPuente("INTERNO", "No hay permiso para acceder a esta ruta.")
    if e.errno == errno.EROFS:
        return ErrorPuente("INTERNO", "Esta ruta es de solo lectura.")
    raise e


def _listar(raiz: Path, ruta: str) -> dict:
    destino = resolver(raiz, ruta)
    try:
        with os.scandir(destino) as it:
            entradas = list(it)
    except OSError as e:
        raise _traducir(ruta, e) from e
    salida = []
    for entrada in entradas:
        try:
            st = entrada.stat(follow_symlinks=False)
            if entrada.is_symlink():
                tipo = "enlace"
            elif entrada.is_dir(follow_symlinks=False):
                tipo = "carpeta"
            else:
                tipo = "archivo"
        except OSError:
            continue  # desapareció mientras se listaba
        salida.append(
            {
                "nombre": entrada.name,
                "tipo": tipo,
                "tamano": st.st_size,
                "modificado": st.st_mtime_ns,
            }
        )
    salida.sort(key=lambda e: (e["tipo"] != "carpeta", e["nombre"].casefold()))
    return {"entradas": salida}


def _leer(raiz: Path, ruta: str) -> dict:
    destino = resolver(raiz, ruta)
    try:
        with open(destino, "rb") as f:
            st = os.fstat(f.fileno())
            if st.st_size > LIMITE_LECTURA:
                raise ErrorPuente(
                    "ARCHIVO_DEMASIADO_GRANDE",
                    "El archivo supera el límite de 8 MiB.",
                )
            datos = f.read(LIMITE_LECTURA + 1)
    except OSError as e:
        raise _traducir(ruta, e) from e
    if len(datos) > LIMITE_LECTURA:
        raise ErrorPuente(
            "ARCHIVO_DEMASIADO_GRANDE", "El archivo supera el límite de 8 MiB."
        )
    try:
        contenido, codificacion = datos.decode("utf-8"), "utf-8"
    except UnicodeDecodeError:
        contenido, codificacion = base64.b64encode(datos).decode("ascii"), "base64"
    return {
        "contenido": contenido,
        "codificacion": codificacion,
        "modificado": st.st_mtime_ns,
    }


def _escribir(
    raiz: Path, ruta: str, datos: bytes, modificado_esperado: int | None
) -> dict:
    destino = resolver(raiz, ruta)
    try:
        previo = os.stat(destino)
    except FileNotFoundError:
        previo = None
    except OSError as e:
        raise _traducir(ruta, e) from e
    if previo is not None and os.path.isdir(destino):
        raise ErrorPuente("ES_CARPETA", f"Es una carpeta: {ruta}.")
    if modificado_esperado is not None and (
        previo is None or previo.st_mtime_ns != modificado_esperado
    ):
        raise ErrorPuente(
            "CONFLICTO", "El archivo cambió en el disco desde que se leyó."
        )
    if not destino.parent.is_dir():
        raise ErrorPuente("NO_EXISTE", "La carpeta padre no existe.")
    temporal = destino.parent / f".puente-{secrets.token_hex(8)}.tmp"
    try:
        fd = os.open(temporal, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o666)
        with os.fdopen(fd, "wb") as f:
            if previo is not None:
                os.fchmod(f.fileno(), previo.st_mode & 0o7777)
            f.write(datos)
            f.flush()
            os.fsync(f.fileno())
            modificado = os.fstat(f.fileno()).st_mtime_ns  # el rename lo conserva
        os.replace(temporal, destino)
    except OSError as e:
        raise _traducir(ruta, e) from e
    finally:
        try:
            os.unlink(temporal)  # solo queda si algo falló antes del replace
        except FileNotFoundError:
            pass
    return {"modificado": modificado}


def _crear(raiz: Path, ruta: str, tipo: str) -> dict:
    destino = resolver(raiz, ruta, seguir_enlace_final=False)
    if os.path.lexists(destino):
        raise ErrorPuente("YA_EXISTE", f"Ya existe: {ruta or '/'}.")
    try:
        if tipo == "carpeta":
            os.makedirs(destino)
        else:
            os.makedirs(destino.parent, exist_ok=True)
            with open(destino, "xb"):
                pass
    except OSError as e:
        raise _traducir(ruta, e) from e
    return {}


def _renombrar(raiz: Path, desde: str, hasta: str) -> dict:
    origen = resolver(raiz, desde, seguir_enlace_final=False)
    destino = resolver(raiz, hasta, seguir_enlace_final=False)
    base = Path(os.path.realpath(raiz))
    if origen == base or destino == base:
        raise ErrorPuente("RUTA_INVALIDA", "No se puede renombrar la raíz.")
    if not os.path.lexists(origen):
        raise ErrorPuente("NO_EXISTE", f"No existe: {desde}.")
    if os.path.lexists(destino):
        raise ErrorPuente("YA_EXISTE", f"Ya existe: {hasta}.")
    if origen in destino.parents:
        raise ErrorPuente("RUTA_INVALIDA", "No se puede mover una carpeta dentro de sí misma.")
    try:
        os.rename(origen, destino)
    except OSError as e:
        raise _traducir(hasta, e) from e
    return {}


def _borrar(raiz: Path, ruta: str) -> dict:
    destino = resolver(raiz, ruta, seguir_enlace_final=False)
    if destino == Path(os.path.realpath(raiz)):
        raise ErrorPuente("RUTA_INVALIDA", "No se puede borrar la raíz.")
    if not os.path.lexists(destino):
        raise ErrorPuente("NO_EXISTE", f"No existe: {ruta}.")
    try:
        if os.path.isdir(destino) and not os.path.islink(destino):
            shutil.rmtree(destino)
        else:
            os.unlink(destino)
    except OSError as e:
        raise _traducir(ruta, e) from e
    return {}


def registrar(servidor: "Servidor") -> None:
    """Registra los métodos ``archivos.*`` en el enrutador del servidor."""

    def en_hilo(funcion: Callable[..., dict], *args: Any) -> "asyncio.Future[dict]":
        # El trabajo de disco corre en un hilo: si la conexión se cae y se
        # cancela la espera, la operación termina entera (o no empieza).
        return asyncio.to_thread(funcion, servidor.config.raiz, *args)

    async def listar(params: dict, conexion: "Conexion") -> dict:
        return await en_hilo(_listar, _texto(params, "ruta"))

    async def leer(params: dict, conexion: "Conexion") -> dict:
        return await en_hilo(_leer, _texto(params, "ruta"))

    async def escribir(params: dict, conexion: "Conexion") -> dict:
        ruta = _texto(params, "ruta")
        contenido = _texto(params, "contenido")
        codificacion = params.get("codificacion", "utf-8")
        esperado = params.get("modificado_esperado")
        if esperado is not None and (
            not isinstance(esperado, int) or isinstance(esperado, bool)
        ):
            raise ErrorPuente("PARAMS_INVALIDOS", "«modificado_esperado» debe ser un entero.")
        if codificacion == "utf-8":
            try:
                datos = contenido.encode("utf-8")
            except UnicodeEncodeError:
                raise ErrorPuente("PARAMS_INVALIDOS", "El contenido no es UTF-8 válido.")
        elif codificacion == "base64":
            try:
                datos = base64.b64decode(contenido, validate=True)
            except binascii.Error:
                raise ErrorPuente("PARAMS_INVALIDOS", "El contenido no es base64 válido.")
        else:
            raise ErrorPuente("PARAMS_INVALIDOS", "«codificacion» debe ser «utf-8» o «base64».")
        return await en_hilo(_escribir, ruta, datos, esperado)

    async def crear(params: dict, conexion: "Conexion") -> dict:
        ruta = _texto(params, "ruta")
        tipo = params["tipo"]
        if tipo not in ("archivo", "carpeta"):
            raise ErrorPuente("PARAMS_INVALIDOS", "«tipo» debe ser «archivo» o «carpeta».")
        return await en_hilo(_crear, ruta, tipo)

    async def renombrar(params: dict, conexion: "Conexion") -> dict:
        return await en_hilo(_renombrar, _texto(params, "desde"), _texto(params, "hasta"))

    async def borrar(params: dict, conexion: "Conexion") -> dict:
        return await en_hilo(_borrar, _texto(params, "ruta"))

    for nombre, manejador in (
        ("listar", listar),
        ("leer", leer),
        ("escribir", escribir),
        ("crear", crear),
        ("renombrar", renombrar),
        ("borrar", borrar),
    ):
        servidor.enrutador.registrar(f"archivos.{nombre}", manejador)
