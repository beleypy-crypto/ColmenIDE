import asyncio

import pytest
from websockets.asyncio.client import connect
from websockets.exceptions import InvalidStatus

from conftest import Cliente, ErrorRemoto
from puente.protocolo import ErrorPuente
from puente import VERSION


async def test_info(cliente):
    r = await cliente.llamar("puente.info")
    assert r["version"] == VERSION and r["protocolo"] == 1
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
    assert ra["version"] == rb["version"] == VERSION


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
    assert (await cliente.llamar("puente.info"))["version"] == VERSION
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


async def _esperar_lineas(ruta, n, tiempo=5.0):
    limite = asyncio.get_running_loop().time() + tiempo
    while asyncio.get_running_loop().time() < limite:
        if ruta.exists() and len(ruta.read_text().split()) >= n:
            break
        await asyncio.sleep(0.02)
    return ruta.read_text().split() if ruta.exists() else []


async def test_wake_lock(puente, tmp_path):
    registro = tmp_path / "wakelock.log"
    puente.cambiar_procesos_vivos(1)
    puente.cambiar_procesos_vivos(2)
    puente.cambiar_procesos_vivos(1)
    assert await _esperar_lineas(registro, 1) == ["lock"]
    puente.cambiar_procesos_vivos(0)
    assert await _esperar_lineas(registro, 2) == ["lock", "unlock"]


async def test_wake_lock_mientras_haya_un_cliente_conectado(puente, crear_cliente, tmp_path):
    # Sin esto, el teléfono puede dormir el proceso con la app abierta y el puente «se cae» solo.
    registro = tmp_path / "wakelock.log"
    cliente = await crear_cliente(puente)
    assert await _esperar_lineas(registro, 1) == ["lock"]
    otro = await crear_cliente(puente)
    await cliente.cerrar()
    await asyncio.sleep(0.3)
    assert registro.read_text().split() == ["lock"]  # queda uno conectado: se mantiene
    await otro.cerrar()
    assert await _esperar_lineas(registro, 2) == ["lock", "unlock"]


async def test_wake_lock_no_bloquea_el_bucle(crear_puente, tmp_path):
    lento = tmp_path / "lento.sh"
    lento.write_text("#!/bin/sh\nsleep 1\n")
    lento.chmod(0o755)
    servidor = await crear_puente(comando_wake_lock=[str(lento)])
    t0 = asyncio.get_running_loop().time()
    servidor.cambiar_procesos_vivos(1)
    assert asyncio.get_running_loop().time() - t0 < 0.3


async def test_wake_lock_con_comando_no_ejecutable_no_falla(crear_puente, tmp_path):
    ruta = tmp_path / "noejecutable"
    ruta.write_text("x")
    servidor = await crear_puente(
        comando_wake_lock=[str(ruta)], comando_wake_unlock=[str(ruta)]
    )
    servidor.cambiar_procesos_vivos(1)
    servidor.cambiar_procesos_vivos(0)
    await asyncio.sleep(0.2)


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


async def _cliente_que_no_lee(puerto):
    lector, escritor = await asyncio.open_connection("127.0.0.1", puerto)
    sock = escritor.get_extra_info("socket")
    import socket as _s

    sock.setsockopt(_s.SOL_SOCKET, _s.SO_RCVBUF, 4096)
    escritor.write(
        b"GET / HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
        b"Sec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"
        b"Authorization: Bearer prueba\r\n\r\n"
    )
    await escritor.drain()
    await lector.readuntil(b"\r\n\r\n")
    return lector, escritor


async def test_detener_con_cliente_que_no_lee(crear_puente):
    servidor = await crear_puente()
    limpiada = asyncio.Event()

    async def inunda(params, conexion):
        conexion.al_cerrar.append(limpiada.set)
        for i in range(200):
            await conexion.emitir("e", {"datos": "x" * 1_000_000})
        return {}

    servidor.enrutador.registrar("t.inunda", inunda)
    lector, escritor = await _cliente_que_no_lee(servidor.puerto)
    import struct

    carga = b'{"id": 1, "metodo": "t.inunda", "params": {}}'
    mascara = b"\0\0\0\0"
    escritor.write(struct.pack("!BB", 0x81, 0x80 | len(carga)) + mascara + carga)
    await escritor.drain()
    await asyncio.sleep(0.5)  # el escritor del servidor queda atascado en drain()
    await asyncio.wait_for(servidor.detener(), 10)
    await asyncio.wait_for(limpiada.wait(), 5)
    escritor.close()


async def test_escritor_sobrevive_a_un_mensaje_imposible(puente, cliente):
    conexion = next(iter(puente._conexiones))
    conexion._responder('{"id": 99, "resultado": {"t": "\udcff"}}')
    # el mensaje con surrogate no mata el escritor: la siguiente llamada responde
    assert (await cliente.llamar("puente.info"))["protocolo"] == 1


async def test_escritor_sobrevive_a_un_fallo_inesperado(puente, cliente, monkeypatch):
    conexion = next(iter(puente._conexiones))
    original = conexion._ws.enviar
    n = {"v": 0}

    async def fallando(texto):
        n["v"] += 1
        if n["v"] == 1:
            raise RuntimeError("boom")
        await original(texto)

    monkeypatch.setattr(conexion._ws, "enviar", fallando)
    conexion._responder('{"id": 98, "resultado": {}}')
    assert (await cliente.llamar("puente.info"))["protocolo"] == 1


def test_comando_de_wake_lock_tiene_30_s(monkeypatch):
    from puente import servidor as modulo

    capturado = {}
    monkeypatch.setattr(modulo.subprocess, "run", lambda c, **k: capturado.update(k))
    modulo._ejecutar_comando(["termux-wake-lock"])
    assert capturado["timeout"] == 30


async def test_registra_conexiones_y_rechazos_sin_filtrar_el_token(
    crear_puente, crear_cliente, caplog
):
    import logging

    from conftest import Cliente
    from websockets.exceptions import InvalidStatus

    caplog.set_level(logging.INFO, logger="puente")
    servidor = await crear_puente(token="tok-ultra-secreto-xyz")
    malo = Cliente(servidor.puerto, token="otro-token-erroneo")
    with pytest.raises(InvalidStatus):
        await malo.conectar()
    bueno = Cliente(servidor.puerto, token="tok-ultra-secreto-xyz")
    await bueno.conectar()
    await bueno.llamar("puente.info")
    await bueno.cerrar()
    for _ in range(40):
        if "desconect" in caplog.text:
            break
        await asyncio.sleep(0.05)
    mensajes = [r.getMessage() for r in caplog.records if r.levelno == logging.INFO]
    assert any("401" in m for m in mensajes)
    assert any("aceptada" in m for m in mensajes)
    assert any("desconect" in m for m in mensajes)
    assert "tok-ultra-secreto-xyz" not in caplog.text
    assert "otro-token-erroneo" not in caplog.text


async def test_avisa_en_el_registro_si_el_bucle_se_queda_parado(crear_puente, caplog):
    # Así se distingue «el teléfono congeló el puente» de «el puente iba bien»: queda escrito en puente.log.
    import logging
    import time

    caplog.set_level(logging.WARNING)
    await crear_puente(vigilancia_intervalo=0.05, vigilancia_umbral=0.3)
    await asyncio.sleep(0.2)
    time.sleep(0.7)  # bloquea el bucle a propósito
    await asyncio.sleep(0.2)
    assert any("estuvo parado" in r.getMessage() for r in caplog.records)


async def test_no_avisa_si_todo_va_bien(crear_puente, caplog):
    import logging

    caplog.set_level(logging.WARNING)
    await crear_puente(vigilancia_intervalo=0.05, vigilancia_umbral=0.3)
    await asyncio.sleep(0.5)
    assert not any("estuvo parado" in r.getMessage() for r in caplog.records)


async def test_el_registro_dice_si_el_wake_lock_funcionó(puente, tmp_path, caplog):
    import logging

    caplog.set_level(logging.INFO)
    puente.cambiar_procesos_vivos(1)
    await _esperar_lineas(tmp_path / "wakelock.log", 1)
    await asyncio.sleep(0.2)
    assert any("wake lock" in r.getMessage().lower() and "0" in r.getMessage() for r in caplog.records)


def test_diagnostico_del_proceso_dice_si_android_lo_tiene_aparcado(tmp_path):
    # Con esto el registro distingue «aparcado (en caché)» de «en primer plano» cuando el puente se queda parado.
    from puente.servidor import diagnostico_proceso

    proc = tmp_path / "proc"
    proc.mkdir()
    (proc / "oom_score_adj").write_text("905\n")
    (proc / "cgroup").write_text("0::/uid_10345/pid_4242\n")
    cg = tmp_path / "cg" / "uid_10345" / "pid_4242"
    cg.mkdir(parents=True)
    (cg / "cgroup.events").write_text("populated 1\nfrozen 1\n")
    texto = diagnostico_proceso(proc, tmp_path / "cg")
    assert "oom_adj=905" in texto
    assert "en caché" in texto
    assert "cgroup=/uid_10345/pid_4242" in texto
    assert "congelado=sí" in texto


def test_diagnostico_del_proceso_con_primer_plano_y_sin_permisos(tmp_path):
    from puente.servidor import diagnostico_proceso

    proc = tmp_path / "proc"
    proc.mkdir()
    (proc / "oom_score_adj").write_text("200\n")
    texto = diagnostico_proceso(proc, tmp_path / "no-existe")
    assert "oom_adj=200" in texto and "en caché" not in texto
    assert "cgroup=?" in texto and "congelado=?" in texto
    assert "oom_adj=?" in diagnostico_proceso(tmp_path / "vacio", tmp_path)


# --- Puente «por demanda»: se apaga solo si nadie lo usa ---------------------------------------


async def _esperar_evento(evento: asyncio.Event, tiempo: float) -> bool:
    try:
        await asyncio.wait_for(evento.wait(), tiempo)
        return True
    except TimeoutError:
        return False


async def test_en_reposo_pide_apagarse_si_nadie_lo_usa(crear_puente):
    servidor = await crear_puente(reposo=0.3)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    assert await _esperar_evento(pedido, 3.0)


async def test_no_se_apaga_mientras_haya_un_cliente(crear_puente, crear_cliente):
    servidor = await crear_puente(reposo=0.3)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    cliente = await crear_cliente(servidor)
    assert not await _esperar_evento(pedido, 1.2)
    await cliente.cerrar()
    assert await _esperar_evento(pedido, 3.0)


async def test_no_se_apaga_con_un_proceso_vivo(crear_puente, crear_cliente):
    servidor = await crear_puente(reposo=0.3)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    cliente = await crear_cliente(servidor)
    sesion = await cliente.llamar("sesiones.abrir", tipo="proceso", comando="sleep 30")
    await cliente.cerrar()
    assert not await _esperar_evento(pedido, 1.2)  # el proceso sigue: es trabajo del usuario
    await servidor.sesiones.cerrar_todas()
    assert await _esperar_evento(pedido, 3.0)
    assert sesion


async def test_sin_reposo_configurado_nunca_se_apaga(crear_puente):
    servidor = await crear_puente(reposo=0.0)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    assert not await _esperar_evento(pedido, 1.0)


async def test_no_se_apaga_con_un_servidor_de_lenguaje_en_gracia(crear_puente, crear_cliente, tmp_path):
    import sys

    espera = tmp_path / "espera.py"
    espera.write_text("import time\ntime.sleep(30)\n")
    servidor = await crear_puente(reposo=0.3, gracia_lsp=1.5, comandos_lsp={"d": [sys.executable, str(espera)]})
    (servidor.config.raiz / "demo").mkdir(parents=True)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    cliente = await crear_cliente(servidor)
    await cliente.llamar("lsp.iniciar", servidor="d", proyecto="demo", cliente_id="c")
    await cliente.cerrar()
    assert not await _esperar_evento(pedido, 1.0)   # en gracia: la app puede volver a reclamarlo
    assert await _esperar_evento(pedido, 6.0)       # caducó la gracia: ya no hay nada que atender


async def test_no_se_apaga_con_un_comando_de_git_que_modifica_en_curso(crear_puente):
    # Un clone/push largo no puede cortarse porque la app pasó a segundo plano.
    from puente import git

    servidor = await crear_puente(reposo=0.3)
    pedido = asyncio.Event()
    servidor.al_reposo = pedido.set
    tarea = asyncio.get_running_loop().create_task(asyncio.sleep(30))
    git._TAREAS_MUTANTES.add(tarea)
    try:
        assert not await _esperar_evento(pedido, 1.2)
    finally:
        git._TAREAS_MUTANTES.discard(tarea)
        tarea.cancel()
    assert await _esperar_evento(pedido, 3.0)


async def test_al_pedir_el_reposo_ya_no_acepta_conexiones_nuevas(crear_puente):
    servidor = await crear_puente(reposo=0.2)
    escuchando = []
    servidor.al_reposo = lambda: escuchando.append(servidor._servidor.is_serving())
    for _ in range(100):
        if escuchando:
            break
        await asyncio.sleep(0.05)
    assert escuchando == [False]

