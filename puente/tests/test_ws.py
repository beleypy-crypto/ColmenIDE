import asyncio

import pytest
from websockets.asyncio.client import connect
from websockets.exceptions import ConnectionClosed, InvalidStatus

from puente.ws import aceptar

CABECERAS = {"Authorization": "Bearer t"}


@pytest.fixture
async def servidor():
    arrancados = []

    async def arrancar(max_mensaje: int = 16 * 1024 * 1024):
        async def manejador(lector, escritor):
            ws = await aceptar(
                lector,
                escritor,
                autorizar=lambda c: c.get("authorization") == "Bearer t",
                max_mensaje=max_mensaje,
            )
            if ws is None:
                return
            while (texto := await ws.recibir()) is not None:
                await ws.enviar(texto)
            await ws.cerrar()

        srv = await asyncio.start_server(manejador, "127.0.0.1", 0)
        arrancados.append(srv)
        return srv.sockets[0].getsockname()[1]

    yield arrancar
    for srv in arrancados:
        srv.close()
        await srv.wait_closed()


async def test_rechaza_sin_token(servidor):
    puerto = await servidor()
    with pytest.raises(InvalidStatus) as e:
        async with connect(f"ws://127.0.0.1:{puerto}"):
            pass
    assert e.value.response.status_code == 401


async def test_rechaza_peticion_no_websocket(servidor):
    puerto = await servidor()
    lector, escritor = await asyncio.open_connection("127.0.0.1", puerto)
    escritor.write(b"GET / HTTP/1.1\r\nHost: x\r\n\r\n")
    await escritor.drain()
    linea = await lector.readline()
    assert b"400" in linea
    escritor.close()


async def test_eco_con_tildes_y_emoji(servidor):
    puerto = await servidor()
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await ws.send("hola ñ 😀")
        assert await ws.recv() == "hola ñ 😀"


async def test_eco_de_1_mib(servidor):
    puerto = await servidor()
    texto = "x" * 1_048_576
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await ws.send(texto)
        assert await ws.recv() == texto


async def test_mensaje_fragmentado(servidor):
    puerto = await servidor()
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await ws.send(["ho", "la"])
        assert await ws.recv() == "hola"


async def test_ping_recibe_pong(servidor):
    puerto = await servidor()
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await (await ws.ping())


async def test_binario_cierra_1003(servidor):
    puerto = await servidor()
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await ws.send(b"\x00")
        with pytest.raises(ConnectionClosed):
            await ws.recv()
        assert ws.close_code == 1003


async def test_demasiado_grande_cierra_1009(servidor):
    puerto = await servidor(max_mensaje=1024)
    async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=CABECERAS) as ws:
        await ws.send("x" * 2048)
        with pytest.raises(ConnectionClosed):
            await ws.recv()
        assert ws.close_code == 1009
