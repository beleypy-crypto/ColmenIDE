"""Fixtures compartidas por todas las pruebas del puente."""

import asyncio
import json
import stat
from collections.abc import Callable

import pytest
from websockets.asyncio.client import connect

from puente.servidor import Config, Servidor

TOKEN = "prueba"


class ErrorRemoto(Exception):
    def __init__(self, codigo: str, mensaje: str):
        super().__init__(f"{codigo}: {mensaje}")
        self.codigo = codigo
        self.mensaje = mensaje


class Cliente:
    """Cliente de pruebas: correlaciona respuestas y guarda los eventos recibidos."""

    def __init__(self, puerto: int, token: str = TOKEN):
        self.puerto = puerto
        self.token = token
        self._ws = None
        self._lectora: asyncio.Task | None = None
        self._siguiente_id = 1
        self._pendientes: dict[int, asyncio.Future] = {}
        self._sin_id: asyncio.Queue[dict] = asyncio.Queue()
        self._eventos: list[dict] = []
        self._cambio = asyncio.Condition()

    async def conectar(self) -> None:
        self._ws = await connect(
            f"ws://127.0.0.1:{self.puerto}",
            additional_headers={"Authorization": f"Bearer {self.token}"},
            max_size=None,
        )
        self._lectora = asyncio.create_task(self._leer())

    async def _leer(self) -> None:
        try:
            async for crudo in self._ws:
                msg = json.loads(crudo)
                if "evento" in msg:
                    async with self._cambio:
                        self._eventos.append(msg)
                        self._cambio.notify_all()
                elif msg.get("id") is None:
                    self._sin_id.put_nowait(msg)
                else:
                    futuro = self._pendientes.pop(msg["id"], None)
                    if futuro is not None and not futuro.done():
                        futuro.set_result(msg)
        except Exception:
            pass
        finally:
            for futuro in self._pendientes.values():
                if not futuro.done():
                    futuro.set_exception(ConnectionError("conexión cerrada"))
            self._pendientes.clear()
            async with self._cambio:
                self._cambio.notify_all()

    async def llamar(self, metodo: str, **params) -> dict:
        id_ = self._siguiente_id
        self._siguiente_id += 1
        futuro = asyncio.get_running_loop().create_future()
        self._pendientes[id_] = futuro
        await self._ws.send(json.dumps({"id": id_, "metodo": metodo, "params": params}))
        msg = await asyncio.wait_for(futuro, 10)
        if "error" in msg:
            raise ErrorRemoto(msg["error"]["codigo"], msg["error"]["mensaje"])
        return msg["resultado"]

    async def enviar_crudo(self, texto: str) -> dict:
        """Envía texto tal cual y devuelve la siguiente respuesta sin id."""
        await self._ws.send(texto)
        return await asyncio.wait_for(self._sin_id.get(), 10)

    async def esperar_evento(
        self,
        nombre: str,
        condicion: Callable[[dict], bool] = lambda p: True,
        tiempo: float = 5.0,
    ) -> dict:
        """Devuelve (y consume) los params del primer evento que cumpla.

        Incluye los eventos que llegaron antes de llamar a este método.
        """

        def buscar() -> dict | None:
            for i, ev in enumerate(self._eventos):
                if ev["evento"] == nombre and condicion(ev["params"]):
                    return self._eventos.pop(i)["params"]
            return None

        async def esperar() -> dict:
            async with self._cambio:
                while (hallado := buscar()) is None:
                    if self._lectora.done():
                        raise ConnectionError("conexión cerrada")
                    await self._cambio.wait()
                return hallado

        try:
            return await asyncio.wait_for(esperar(), tiempo)
        except TimeoutError:
            raise TimeoutError(f"No llegó el evento {nombre!r} en {tiempo} s") from None

    async def cerrar(self) -> None:
        if self._ws is not None:
            await self._ws.close()
        if self._lectora is not None:
            await self._lectora
        self._eventos.clear()

    async def reconectar(self) -> None:
        await self.cerrar()
        self._pendientes.clear()
        await self.conectar()


@pytest.fixture(autouse=True)
def hogar_aislado(tmp_path, monkeypatch):
    hogar = tmp_path / "hogar"
    hogar.mkdir()
    monkeypatch.setenv("HOME", str(hogar))
    monkeypatch.setenv("GIT_CONFIG_NOSYSTEM", "1")


@pytest.fixture
async def crear_puente(tmp_path):
    arrancados: list[Servidor] = []
    guion = tmp_path / "wakelock.sh"
    guion.write_text(f'#!/bin/sh\necho "$1" >> "{tmp_path / "wakelock.log"}"\n')
    guion.chmod(guion.stat().st_mode | stat.S_IXUSR)

    async def fabrica(**cambios_config) -> Servidor:
        campos = dict(
            token=TOKEN,
            raiz=tmp_path / "raiz",
            dir_estado=tmp_path / "estado",
            puerto=0,
            comando_wake_lock=[str(guion), "lock"],
            comando_wake_unlock=[str(guion), "unlock"],
        )
        campos.update(cambios_config)
        servidor = Servidor(Config(**campos))
        await servidor.iniciar()
        arrancados.append(servidor)
        return servidor

    yield fabrica
    for servidor in arrancados:
        await servidor.detener()


@pytest.fixture
async def crear_cliente():
    clientes: list[Cliente] = []

    async def fabrica(servidor: Servidor) -> Cliente:
        cliente = Cliente(servidor.puerto)
        await cliente.conectar()
        clientes.append(cliente)
        return cliente

    yield fabrica
    for cliente in clientes:
        await cliente.cerrar()


@pytest.fixture
async def puente(crear_puente) -> Servidor:
    return await crear_puente()


@pytest.fixture
async def cliente(crear_cliente, puente) -> Cliente:
    return await crear_cliente(puente)
