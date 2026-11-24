import asyncio

import pytest
from websockets.asyncio.client import connect
from websockets.exceptions import InvalidStatus

from conftest import Cliente, ErrorRemoto
from puente.protocolo import ErrorPuente


async def test_info(cliente):
    r = await cliente.llamar("puente.info")
    assert r["version"] == "0.1.0" and r["protocolo"] == 1
    assert isinstance(r["termux"], bool) and r["python"] and r["raiz"]


async def test_json_invalido_da_mensaje_invalido(cliente):
    r = await cliente.enviar_crudo("{no json")
    assert r["id"] is None and r["error"]["codigo"] == "MENSAJE_INVALIDO"


async def test_mensaje_sin_metodo_da_mensaje_invalido(cliente):
    r = await cliente.enviar_crudo('{"id": 1}')
    assert r["id"] is None and r["error"]["codigo"] == "MENSAJE_INVALIDO"


async def test_metodo_desconocido(cliente):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("no.existe")
    assert e.value.codigo == "METODO_DESCONOCIDO"


async def test_dos_clientes_a_la_vez(puente, crear_cliente):
    a, b = await crear_cliente(puente), await crear_cliente(puente)
    ra, rb = await asyncio.gather(a.llamar("puente.info"), b.llamar("puente.info"))
    assert ra["version"] == rb["version"] == "0.1.0"


async def test_token_incorrecto_401(puente):
    with pytest.raises(InvalidStatus) as e:
        async with connect(
            f"ws://127.0.0.1:{puente.puerto}",
            additional_headers={"Authorization": "Bearer otro"},
        ):
            pass
    assert e.value.response.status_code == 401


async def test_errores_de_manejadores(puente, cliente):
    async def lanza(codigo):
        async def manejador(params, conexion):
            raise codigo

        return manejador

    puente.enrutador.registrar("t.puente", await lanza(ErrorPuente("NO_EXISTE", "x")))
    puente.enrutador.registrar("t.clave", await lanza(KeyError("falta")))
    puente.enrutador.registrar("t.valor", await lanza(ValueError("mal")))
    puente.enrutador.registrar("t.otro", await lanza(RuntimeError("boom")))
    for metodo, codigo in [
        ("t.puente", "NO_EXISTE"),
        ("t.clave", "PARAMS_INVALIDOS"),
        ("t.valor", "PARAMS_INVALIDOS"),
        ("t.otro", "INTERNO"),
    ]:
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar(metodo)
        assert e.value.codigo == codigo


async def test_operacion_lenta_no_bloquea_otras(puente, cliente):
    soltar = asyncio.Event()

    async def lento(params, conexion):
        await soltar.wait()
        return {}

    puente.enrutador.registrar("t.lento", lento)
    tarea = asyncio.create_task(cliente.llamar("t.lento"))
    await asyncio.sleep(0.05)
    assert (await cliente.llamar("puente.info"))["version"] == "0.1.0"
    soltar.set()
    await tarea


async def test_evento_antes_de_esperar_se_conserva_y_no_se_pierde_en_llamar(
    puente, cliente
):
    async def emite(params, conexion):
        assert await conexion.emitir("hola", {"n": params["n"]})
        return {}

    puente.enrutador.registrar("t.emite", emite)
    await cliente.llamar("t.emite", n=1)
    await cliente.llamar("puente.info")  # el evento llega mientras se espera esto
    assert await cliente.esperar_evento("hola", lambda p: p["n"] == 1) == {"n": 1}


async def test_cola_llena_descarta_eventos_pero_no_respuestas(crear_puente, crear_cliente):
    servidor = await crear_puente(max_cola_eventos=2)
    resultados = []

    async def inunda(params, conexion):
        for i in range(5):  # sin ceder el control: el escritor no vacía la cola
            resultados.append(await conexion.emitir("e", {"i": i}))
        return {}

    servidor.enrutador.registrar("t.inunda", inunda)
    cli = await crear_cliente(servidor)
    await cli.llamar("t.inunda")
    assert resultados == [True, True, False, False, False]
    assert await cli.esperar_evento("e") == {"i": 0}
    assert await cli.esperar_evento("e") == {"i": 1}


async def test_al_cerrar_se_ejecuta(puente, cliente):
    cerrada = asyncio.Event()

    async def registra(params, conexion):
        conexion.al_cerrar.append(cerrada.set)
        return {}

    puente.enrutador.registrar("t.registra", registra)
    await cliente.llamar("t.registra")
    await cliente.cerrar()
    await asyncio.wait_for(cerrada.wait(), 5)


async def test_reconectar(cliente):
    await cliente.reconectar()
    assert (await cliente.llamar("puente.info"))["protocolo"] == 1


async def test_wake_lock(puente, tmp_path):
    registro = tmp_path / "wakelock.log"
    puente.cambiar_procesos_vivos(1)
    puente.cambiar_procesos_vivos(2)
    puente.cambiar_procesos_vivos(1)
    assert registro.read_text().split() == ["lock"]
    puente.cambiar_procesos_vivos(0)
    assert registro.read_text().split() == ["lock", "unlock"]


async def test_wake_lock_sin_comando_no_falla(crear_puente):
    servidor = await crear_puente(
        comando_wake_lock=["no-existe-xyz"], comando_wake_unlock=["no-existe-xyz"]
    )
    servidor.cambiar_procesos_vivos(1)
    servidor.cambiar_procesos_vivos(0)


async def test_iniciar_crea_raiz_y_estado(puente):
    assert puente.config.raiz.is_dir() and puente.config.dir_estado.is_dir()


async def test_detener_con_cliente_conectado(crear_puente, crear_cliente):
    servidor = await crear_puente()
    await crear_cliente(servidor)
    await asyncio.wait_for(servidor.detener(), 5)
