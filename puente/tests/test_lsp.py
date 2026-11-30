"""Pruebas de ``lsp.*`` con un servidor de lenguaje falso (JSON-RPC por tuberías)."""

import asyncio
import os
import signal
import sys

import pytest

from conftest import ErrorRemoto

SERVIDOR_FALSO = r'''
import json, os, sys

pidfile = sys.argv[1] if len(sys.argv) > 1 else None
if pidfile:
    with open(pidfile, "w") as f:
        f.write(str(os.getpid()))

entrada, salida = sys.stdin.buffer, sys.stdout.buffer
notas = []

def enviar(obj):
    cuerpo = json.dumps(obj).encode()
    salida.write(b"Content-Length: %d\r\n\r\n" % len(cuerpo) + cuerpo)
    salida.flush()

while True:
    longitud = None
    while True:
        linea = entrada.readline()
        if not linea:
            sys.exit(0)
        if linea in (b"\r\n", b"\n"):
            break
        nombre, _, valor = linea.decode().partition(":")
        if nombre.lower() == "content-length":
            longitud = int(valor)
    msg = json.loads(entrada.read(longitud))
    metodo = msg.get("method")
    if metodo == "nota":
        notas.append(msg["params"]["n"])
    elif metodo == "lista":
        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": notas})
    elif metodo == "eco":
        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"cwd": os.getcwd(), "params": msg["params"]}})
    elif metodo == "basura":
        salida.write(b"Content-Length: nada\r\n\r\nContent-Length: 5\r\n\r\n{nope")
        salida.flush()
        enviar({"jsonrpc": "2.0", "method": "despues", "params": {}})
    elif metodo == "morir":
        sys.exit(3)
'''


@pytest.fixture
def falso(tmp_path):
    guion = tmp_path / "lsp_falso.py"
    guion.write_text(SERVIDOR_FALSO)
    return guion


@pytest.fixture
async def entorno(tmp_path, falso, crear_puente, crear_cliente):
    pidfile = tmp_path / "lsp.pid"
    servidor = await crear_puente(
        comandos_lsp={
            "falso": [sys.executable, str(falso), str(pidfile)],
            "ausente": None,
        }
    )
    (servidor.config.raiz / "demo").mkdir(parents=True)
    cliente = await crear_cliente(servidor)
    return servidor, cliente, pidfile


def _respuesta(id_):
    return lambda p: p["mensaje"].get("id") == id_


async def test_iniciar_y_eco(entorno):
    servidor, cliente, _ = entorno
    r = await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo")
    ruta = os.path.realpath(servidor.config.raiz / "demo")
    assert r["ruta"] == ruta
    mensaje = {"jsonrpc": "2.0", "id": 1, "method": "eco", "params": {"texto": "ñandú 😀"}}
    assert await cliente.llamar("lsp.enviar", lsp_id=r["lsp_id"], mensaje=mensaje) == {}
    p = await cliente.esperar_evento("lsp.mensaje", _respuesta(1))
    assert p["lsp_id"] == r["lsp_id"]
    assert p["mensaje"]["result"] == {"cwd": ruta, "params": {"texto": "ñandú 😀"}}


async def test_enviar_respeta_el_orden(entorno):
    _, cliente, _ = entorno
    lsp_id = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    await asyncio.gather(
        *(
            cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "method": "nota", "params": {"n": i}})
            for i in range(200)
        )
    )
    await cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "id": 7, "method": "lista"})
    p = await cliente.esperar_evento("lsp.mensaje", _respuesta(7))
    assert p["mensaje"]["result"] == list(range(200))


async def test_no_instalado(entorno):
    _, cliente, _ = entorno
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.iniciar", servidor="ausente", proyecto="demo")
    assert e.value.codigo == "NO_INSTALADO"
    assert "Ajustes" in e.value.mensaje


async def test_servidor_desconocido(entorno):
    _, cliente, _ = entorno
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.iniciar", servidor="bash", proyecto="demo")
    assert e.value.codigo == "SERVIDOR_DESCONOCIDO"


async def test_proyecto_inexistente(entorno):
    _, cliente, _ = entorno
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="otro")
    assert e.value.codigo == "NO_EXISTE"


async def test_servidor_que_muere_avisa(entorno):
    _, cliente, _ = entorno
    lsp_id = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    await cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "id": 1, "method": "morir"})
    p = await cliente.esperar_evento("lsp.terminado", lambda p: p["lsp_id"] == lsp_id)
    assert p["codigo"] == 3
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "method": "nota", "params": {"n": 1}})
    assert e.value.codigo == "NO_EXISTE"


async def _muerto(pid: int, tiempo: float = 5.0) -> bool:
    limite = asyncio.get_running_loop().time() + tiempo
    while asyncio.get_running_loop().time() < limite:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return True
        await asyncio.sleep(0.05)
    return False


async def test_cerrar_conexion_mata_servidores(entorno):
    _, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo")
    for _ in range(100):
        if pidfile.exists() and pidfile.read_text():
            break
        await asyncio.sleep(0.05)
    pid = int(pidfile.read_text())
    await cliente.cerrar()
    assert await _muerto(pid)


async def test_detener(entorno):
    _, cliente, pidfile = entorno
    lsp_id = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    for _ in range(100):
        if pidfile.exists() and pidfile.read_text():
            break
        await asyncio.sleep(0.05)
    assert await cliente.llamar("lsp.detener", lsp_id=lsp_id) == {}
    assert await _muerto(int(pidfile.read_text()))
    await cliente.esperar_evento("lsp.terminado", lambda p: p["lsp_id"] == lsp_id)


async def test_trama_rota_se_ignora(entorno):
    _, cliente, _ = entorno
    lsp_id = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    await cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "method": "basura"})
    await cliente.esperar_evento("lsp.mensaje", lambda p: p["mensaje"].get("method") == "despues")
    await cliente.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "id": 2, "method": "eco", "params": {}})
    await cliente.esperar_evento("lsp.mensaje", _respuesta(2))


async def test_otra_conexion_no_puede_usarlo(entorno, crear_cliente):
    servidor, cliente, _ = entorno
    lsp_id = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    otro = await crear_cliente(servidor)
    with pytest.raises(ErrorRemoto) as e:
        await otro.llamar("lsp.enviar", lsp_id=lsp_id, mensaje={"jsonrpc": "2.0", "method": "nota", "params": {"n": 1}})
    assert e.value.codigo == "NO_EXISTE"


async def test_limite_de_servidores(entorno, monkeypatch):
    from puente import lsp

    monkeypatch.setattr(lsp, "MAX_SERVIDORES", 2)
    servidor, cliente, _ = entorno
    for nombre in ("b", "c"):
        (servidor.config.raiz / nombre).mkdir()
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo")
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="b")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="c")
    assert e.value.codigo == "DEMASIADOS"


def test_comandos_por_defecto(tmp_path, monkeypatch):
    from puente.lsp import comandos_por_defecto

    bin_ = tmp_path / "bin"
    bin_.mkdir()
    monkeypatch.setenv("PATH", str(bin_))
    monkeypatch.setenv("UV_TOOL_DIR", str(tmp_path / "uvtools"))
    assert comandos_por_defecto() == {"pyright": None, "pyrefly": None, "ruff": None}
    for nombre in ("pyrefly", "ruff"):
        (bin_ / nombre).write_text("#!/bin/sh\n")
        (bin_ / nombre).chmod(0o755)
    assert comandos_por_defecto()["pyright"] is None  # sin uv tool install pyright
    js = tmp_path / "uvtools" / "pyright" / "lib" / "python3.12" / "site-packages" / "pyright" / "dist" / "langserver.index.js"
    js.parent.mkdir(parents=True)
    js.write_text("")
    assert comandos_por_defecto()["pyright"] is None  # falta node
    (bin_ / "node").write_text("#!/bin/sh\n")
    (bin_ / "node").chmod(0o755)
    assert comandos_por_defecto() == {
        "pyright": [str(bin_ / "node"), str(js), "--stdio"],
        "pyrefly": [str(bin_ / "pyrefly"), "lsp"],
        "ruff": [str(bin_ / "ruff"), "server"],
    }


def test_ruta_pyright_prefiere_la_version_mas_nueva_de_python(tmp_path, monkeypatch):
    from puente.lsp import ruta_pyright

    monkeypatch.setenv("UV_TOOL_DIR", str(tmp_path / "t"))
    for v in ("python3.9", "python3.13", "python3.12"):
        js = tmp_path / "t" / "pyright" / "lib" / v / "site-packages" / "pyright" / "dist" / "langserver.index.js"
        js.parent.mkdir(parents=True)
        js.write_text("")
    assert "python3.13" in str(ruta_pyright())  # y no python3.9, que ordena después como texto


def test_ruta_pyright_por_xdg(tmp_path, monkeypatch):
    from puente.lsp import ruta_pyright

    monkeypatch.delenv("UV_TOOL_DIR", raising=False)
    monkeypatch.setenv("XDG_DATA_HOME", str(tmp_path / "datos"))
    js = tmp_path / "datos" / "uv" / "tools" / "pyright" / "lib" / "python3.13" / "site-packages" / "pyright" / "dist" / "langserver.index.js"
    js.parent.mkdir(parents=True)
    js.write_text("")
    assert ruta_pyright() == js


async def test_volver_a_iniciar_para_el_anterior(entorno):
    _, cliente, _ = entorno
    primero = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    segundo = (await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo"))["lsp_id"]
    assert primero != segundo
    await cliente.esperar_evento("lsp.terminado", lambda p: p["lsp_id"] == primero)
    await cliente.llamar("lsp.enviar", lsp_id=segundo, mensaje={"jsonrpc": "2.0", "id": 3, "method": "eco", "params": {}})
    await cliente.esperar_evento("lsp.mensaje", lambda p: p["mensaje"].get("id") == 3)


async def test_los_servidores_de_lenguaje_corren_con_prioridad_baja_y_memoria_limitada(tmp_path, crear_puente, crear_cliente):
    # En un teléfono, un servidor de lenguaje a pleno rendimiento deja sin CPU y sin memoria al propio puente.
    salida = tmp_path / "prioridad.txt"
    codigo = "import os, sys, time; open(sys.argv[1], 'w').write(f\"{os.nice(0)}|{os.environ.get('NODE_OPTIONS', '')}\"); time.sleep(5)"
    servidor = await crear_puente(comandos_lsp={"vigilado": [sys.executable, "-c", codigo, str(salida)]})
    (servidor.config.raiz / "demo").mkdir(parents=True)
    cliente = await crear_cliente(servidor)
    await cliente.llamar("lsp.iniciar", servidor="vigilado", proyecto="demo")
    for _ in range(100):
        if salida.exists() and salida.read_text():
            break
        await asyncio.sleep(0.05)
    nice, _, node = salida.read_text().partition("|")
    assert int(nice) >= 10
    assert "--max-old-space-size=" in node


# --- Servidores reanudables: una caída de la conexión no mata al servidor de lenguaje ---------------


async def _pid(pidfile):
    for _ in range(100):
        if pidfile.exists() and pidfile.read_text():
            return int(pidfile.read_text())
        await asyncio.sleep(0.05)
    raise AssertionError("el servidor falso no arrancó")


async def _conexiones(servidor, cuantas: int, tiempo: float = 5.0) -> None:
    limite = asyncio.get_running_loop().time() + tiempo
    while len(servidor._conexiones) != cuantas:
        assert asyncio.get_running_loop().time() < limite, "el puente no procesó el cierre de la conexión"
        await asyncio.sleep(0.02)


def _vivo(pid: int) -> bool:
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    return True


async def test_con_cliente_id_el_servidor_sobrevive_a_la_caida(entorno):
    # Reiniciar Pyright cuesta CPU y memoria justo cuando el teléfono va peor: mejor conservarlo un rato.
    _, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    pid = await _pid(pidfile)
    servidor = entorno[0]
    await cliente.cerrar()
    await _conexiones(servidor, 0)  # el puente ya procesó el cierre: si lo hubiera matado, estaría muerto
    await asyncio.sleep(0.2)
    assert _vivo(pid)


async def test_reanudar_devuelve_los_servidores_y_siguen_funcionando(entorno, crear_cliente):
    servidor, cliente, pidfile = entorno
    r = await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    await _pid(pidfile)
    await cliente.cerrar()
    nuevo = await crear_cliente(servidor)
    reanudados = await nuevo.llamar("lsp.reanudar", cliente_id="c1")
    assert [(s["lsp_id"], s["servidor"], s["proyecto"]) for s in reanudados["servidores"]] == [(r["lsp_id"], "falso", "demo")]
    assert reanudados["servidores"][0]["ruta"] == r["ruta"]
    mensaje = {"jsonrpc": "2.0", "id": 5, "method": "eco", "params": {"a": 1}}
    await nuevo.llamar("lsp.enviar", lsp_id=r["lsp_id"], mensaje=mensaje)
    p = await nuevo.esperar_evento("lsp.mensaje", _respuesta(5))
    assert p["mensaje"]["result"]["params"] == {"a": 1}


async def test_reanudar_toma_el_servidor_aunque_la_conexion_vieja_siga_abierta(entorno, crear_cliente):
    # Tras una congelación el puente puede ver la conexión nueva antes de enterarse de que la vieja murió.
    servidor, cliente, pidfile = entorno
    r = await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    pid = await _pid(pidfile)
    nuevo = await crear_cliente(servidor)
    assert len((await nuevo.llamar("lsp.reanudar", cliente_id="c1"))["servidores"]) == 1
    await cliente.cerrar()  # la conexión vieja se cierra por fin: no debe llevarse al servidor
    await _conexiones(servidor, 1)
    await asyncio.sleep(0.2)
    assert _vivo(pid)
    await nuevo.llamar("lsp.enviar", lsp_id=r["lsp_id"], mensaje={"jsonrpc": "2.0", "id": 6, "method": "eco", "params": {}})
    await nuevo.esperar_evento("lsp.mensaje", _respuesta(6))


async def test_la_gracia_caduca_y_el_servidor_se_apaga(entorno):
    servidor, cliente, pidfile = entorno
    servidor.config.gracia_lsp = 0.3
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    pid = await _pid(pidfile)
    await cliente.cerrar()
    assert await _muerto(pid, tiempo=3.0)


async def test_otro_cliente_id_no_puede_reanudar(entorno, crear_cliente):
    servidor, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    await _pid(pidfile)
    await cliente.cerrar()
    otro = await crear_cliente(servidor)
    assert (await otro.llamar("lsp.reanudar", cliente_id="distinto"))["servidores"] == []
    assert (await otro.llamar("lsp.reanudar", cliente_id="c1"))["servidores"] != []


async def test_iniciar_de_nuevo_sustituye_al_servidor_que_quedo_en_gracia(entorno, crear_cliente):
    servidor, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    viejo = await _pid(pidfile)
    await cliente.cerrar()
    nuevo = await crear_cliente(servidor)
    pidfile.unlink()
    await nuevo.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    assert await _muerto(viejo)
    assert await _pid(pidfile) != viejo


async def test_si_el_servidor_muere_en_gracia_no_se_rompe_nada(entorno, crear_cliente):
    servidor, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    pid = await _pid(pidfile)
    await cliente.cerrar()
    os.kill(pid, signal.SIGKILL)
    assert await _muerto(pid)
    nuevo = await crear_cliente(servidor)
    assert (await nuevo.llamar("lsp.reanudar", cliente_id="c1"))["servidores"] == []


async def test_cliente_id_invalido(entorno):
    _, cliente, _ = entorno
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id=123)
    assert e.value.codigo == "PARAMS_INVALIDOS"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("lsp.reanudar", cliente_id="")
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_iniciar_sustituye_al_huerfano_de_otro_cliente_id(entorno, crear_cliente):
    # La app reinició (otro cliente_id): el servidor que quedó en gracia no se reclamará nunca.
    servidor, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="viejo")
    viejo = await _pid(pidfile)
    await cliente.cerrar()
    nuevo = await crear_cliente(servidor)
    pidfile.unlink()
    await nuevo.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="otro")
    assert await _muerto(viejo)


async def test_reanudar_varias_veces_no_acumula_ganchos(entorno, crear_cliente):
    servidor, cliente, pidfile = entorno
    await cliente.llamar("lsp.iniciar", servidor="falso", proyecto="demo", cliente_id="c1")
    await _pid(pidfile)
    await cliente.cerrar()
    nuevo = await crear_cliente(servidor)
    for _ in range(5):
        await nuevo.llamar("lsp.reanudar", cliente_id="c1")
    conexion = next(iter(servidor._conexiones))
    assert len(conexion.al_cerrar) == 1

