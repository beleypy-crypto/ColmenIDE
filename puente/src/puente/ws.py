"""Servidor WebSocket mínimo (RFC 6455) solo con la biblioteca estándar."""

import asyncio
import base64
import hashlib
import logging
import struct
from collections.abc import Callable

GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
MAX_CABECERAS = 64 * 1024
TIEMPO_HANDSHAKE = 10.0

OP_CONTINUACION = 0x0
OP_TEXTO = 0x1
OP_BINARIO = 0x2
OP_CIERRE = 0x8
OP_PING = 0x9
OP_PONG = 0xA


class _ErrorProtocolo(Exception):
    def __init__(self, codigo: int):
        super().__init__(codigo)
        self.codigo = codigo


class ConexionWS:
    def __init__(
        self,
        lector: asyncio.StreamReader,
        escritor: asyncio.StreamWriter,
        max_mensaje: int,
    ):
        self._lector = lector
        self._escritor = escritor
        self._max_mensaje = max_mensaje
        self._candado = asyncio.Lock()
        self.cerrada = False

    async def _escribir_trama(
        self, opcode: int, carga: bytes, cierre: bool = False
    ) -> None:
        n = len(carga)
        if n < 126:
            cabecera = struct.pack("!BB", 0x80 | opcode, n)
        elif n < 1 << 16:
            cabecera = struct.pack("!BBH", 0x80 | opcode, 126, n)
        else:
            cabecera = struct.pack("!BBQ", 0x80 | opcode, 127, n)
        async with self._candado:
            if self.cerrada and not cierre:
                raise ConnectionError("conexión cerrada")
            self._escritor.write(cabecera + carga)
            await self._escritor.drain()

    async def _leer_trama(self) -> tuple[bool, int, bytes]:
        b1, b2 = await self._lector.readexactly(2)
        fin = bool(b1 & 0x80)
        if b1 & 0x70:
            raise _ErrorProtocolo(1002)
        opcode = b1 & 0x0F
        if not b2 & 0x80:
            raise _ErrorProtocolo(1002)
        longitud = b2 & 0x7F
        if longitud == 126:
            (longitud,) = struct.unpack("!H", await self._lector.readexactly(2))
        elif longitud == 127:
            (longitud,) = struct.unpack("!Q", await self._lector.readexactly(8))
        if opcode >= 0x8 and (longitud > 125 or not fin):
            raise _ErrorProtocolo(1002)
        if longitud > self._max_mensaje:
            raise _ErrorProtocolo(1009)
        mascara = await self._lector.readexactly(4)
        carga = bytearray(await self._lector.readexactly(longitud))
        if longitud:
            # XOR de toda la carga de una vez, con enteros grandes.
            clave = (mascara * (longitud // 4 + 1))[:longitud]
            carga = bytearray(
                (int.from_bytes(carga, "big") ^ int.from_bytes(clave, "big")).to_bytes(
                    longitud, "big"
                )
            )
        return fin, opcode, bytes(carga)

    async def recibir(self) -> str | None:
        """Devuelve el siguiente mensaje de texto completo, o None al cerrarse."""
        partes: list[bytes] = []
        total = 0
        try:
            while True:
                fin, opcode, carga = await self._leer_trama()
                if opcode == OP_PING:
                    await self._escribir_trama(OP_PONG, carga)
                    continue
                if opcode == OP_PONG:
                    continue
                if opcode == OP_CIERRE:
                    await self.cerrar(1000)
                    return None
                if opcode == OP_BINARIO:
                    raise _ErrorProtocolo(1003)
                if opcode == OP_TEXTO:
                    if partes:
                        raise _ErrorProtocolo(1002)
                elif opcode == OP_CONTINUACION:
                    if not partes:
                        raise _ErrorProtocolo(1002)
                else:
                    raise _ErrorProtocolo(1002)
                total += len(carga)
                if total > self._max_mensaje:
                    raise _ErrorProtocolo(1009)
                partes.append(carga)
                if fin:
                    try:
                        return b"".join(partes).decode("utf-8")
                    except UnicodeDecodeError:
                        raise _ErrorProtocolo(1007) from None
        except _ErrorProtocolo as e:
            await self.cerrar(e.codigo)
            return None
        except (asyncio.IncompleteReadError, OSError):
            self._marcar_cerrada()
            return None

    async def enviar(self, texto: str) -> None:
        """Envía un texto; lanza ConnectionError si la conexión ya se cerró."""
        await self._escribir_trama(OP_TEXTO, texto.encode("utf-8", "replace"))

    async def cerrar(self, codigo: int = 1000) -> None:
        if self.cerrada:
            return
        self.cerrada = True
        try:
            await self._escribir_trama(OP_CIERRE, struct.pack("!H", codigo), cierre=True)
        except OSError:
            pass
        self._escritor.close()
        try:
            await self._escritor.wait_closed()
        except OSError:
            pass

    def abortar(self) -> None:
        """Corta el transporte sin esperar (par que no lee, cierre atascado)."""
        self.cerrada = True
        self._escritor.transport.abort()

    def _marcar_cerrada(self) -> None:
        self.cerrada = True
        self._escritor.close()


log = logging.getLogger("puente")


async def _responder(escritor: asyncio.StreamWriter, estado: str) -> None:
    # Solo el estado y la dirección del par: nunca cabeceras (llevan el token).
    par = escritor.get_extra_info("peername")
    log.info("Conexión rechazada (%s) desde %s", estado, par[0] if par else "?")
    escritor.write(
        f"HTTP/1.1 {estado}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".encode()
    )
    try:
        await escritor.drain()
    except OSError:
        pass
    escritor.close()
    try:
        await escritor.wait_closed()
    except OSError:
        pass


async def aceptar(
    lector: asyncio.StreamReader,
    escritor: asyncio.StreamWriter,
    autorizar: Callable[[dict[str, str]], bool],
    max_mensaje: int = 16 * 1024 * 1024,
) -> ConexionWS | None:
    """Realiza el handshake. Devuelve None (tras responder 400/401) si se rechaza."""
    try:
        crudo = await asyncio.wait_for(
            lector.readuntil(b"\r\n\r\n"), TIEMPO_HANDSHAKE
        )
    except TimeoutError:
        await _responder(escritor, "408 Request Timeout")
        return None
    except (asyncio.IncompleteReadError, asyncio.LimitOverrunError, OSError):
        await _responder(escritor, "400 Bad Request")
        return None
    if len(crudo) > MAX_CABECERAS:
        await _responder(escritor, "400 Bad Request")
        return None
    lineas = crudo.decode("latin-1").split("\r\n")
    partes = lineas[0].split(" ")
    cabeceras: dict[str, str] = {}
    for linea in lineas[1:]:
        nombre, sep, valor = linea.partition(":")
        if sep:
            cabeceras[nombre.strip().lower()] = valor.strip()
    clave = cabeceras.get("sec-websocket-key", "")
    valida = (
        len(partes) == 3
        and partes[0] == "GET"
        and cabeceras.get("upgrade", "").lower() == "websocket"
        and "upgrade" in cabeceras.get("connection", "").lower()
        and cabeceras.get("sec-websocket-version") == "13"
        and clave != ""
        and clave.isascii()
    )
    if not valida:
        await _responder(escritor, "400 Bad Request")
        return None
    if not autorizar(cabeceras):
        await _responder(escritor, "401 Unauthorized")
        return None
    aceptacion = base64.b64encode(
        hashlib.sha1((clave + GUID).encode("ascii")).digest()
    ).decode()
    escritor.write(
        (
            "HTTP/1.1 101 Switching Protocols\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Accept: {aceptacion}\r\n\r\n"
        ).encode()
    )
    await escritor.drain()
    return ConexionWS(lector, escritor, max_mensaje)
