"""Pruebas de sesiones: terminales y procesos con PTY real."""

import asyncio
import base64
import os
import signal

import pytest

from conftest import ErrorRemoto
from puente.sesiones import DetectorUrls, Historial


def _decodificar(params: dict) -> str:
    return base64.b64decode(params["datos_b64"]).decode("utf-8", "replace")


async def abrir(cliente, comando=None, tipo="proceso", **extra) -> str:
    params = dict(tipo=tipo, **extra)
    if comando is not None:
        params["comando"] = comando
    return (await cliente.llamar("sesiones.abrir", **params))["sesion_id"]


async def salida_hasta(cliente, sid: str, texto: str, tiempo: float = 5.0) -> str:
    """Acumula eventos sesion.salida de ``sid`` hasta que contengan ``texto``."""
    acumulado = ""
    limite = asyncio.get_running_loop().time() + tiempo
    while texto not in acumulado:
        restante = limite - asyncio.get_running_loop().time()
        params = await cliente.esperar_evento(
            "sesion.salida", lambda p: p["sesion_id"] == sid, tiempo=max(restante, 0.01)
        )
        acumulado += _decodificar(params)
    return acumulado


async def terminada(cliente, sid: str, tiempo: float = 5.0) -> int:
    params = await cliente.esperar_evento(
        "sesion.terminada", lambda p: p["sesion_id"] == sid, tiempo=tiempo
    )
    return params["codigo_salida"]


async def test_terminal_ejecuta_echo(cliente):
    sid = await abrir(cliente, tipo="terminal")
    await cliente.llamar(
        "sesiones.escribir", sesion_id=sid, datos_b64=base64.b64encode(b"echo hola-$((1+1))\n").decode()
    )
    await salida_hasta(cliente, sid, "hola-2")
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)


async def test_proceso_codigo_de_salida(cliente):
    sid = await abrir(cliente, "exit 3")
    assert await terminada(cliente, sid) == 3


async def test_programa_interactivo(cliente):
    sid = await abrir(cliente, 'read -p "Nombre: " n; echo "Hola $n"')
    await salida_hasta(cliente, sid, "Nombre:")
    await cliente.llamar(
        "sesiones.escribir", sesion_id=sid, datos_b64=base64.b64encode(b"Ana\n").decode()
    )
    await salida_hasta(cliente, sid, "Hola Ana")
    assert await terminada(cliente, sid) == 0


async def test_ctrl_c_interrumpe(cliente):
    sid = await abrir(cliente, "sleep 30")
    await asyncio.sleep(0.3)
    await cliente.llamar(
        "sesiones.escribir", sesion_id=sid, datos_b64=base64.b64encode(b"\x03").decode()
    )
    assert await terminada(cliente, sid) == 130


async def test_senal_term(cliente):
    sid = await abrir(cliente, "sleep 30")
    await asyncio.sleep(0.3)
    await cliente.llamar("sesiones.senal", sesion_id=sid, senal="TERM")
    assert await terminada(cliente, sid) == 143


async def test_senal_invalida(cliente):
    sid = await abrir(cliente, "sleep 30")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("sesiones.senal", sesion_id=sid, senal="HUP")
    assert e.value.codigo == "PARAMS_INVALIDOS"
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)


async def test_redimensionar(cliente):
    sid = await abrir(cliente, "sleep 0.5; stty size")
    await cliente.llamar("sesiones.redimensionar", sesion_id=sid, columnas=100, filas=40)
    await salida_hasta(cliente, sid, "40 100")


async def test_tamano_inicial(cliente):
    sid = await abrir(cliente, "stty size", columnas=132, filas=50)
    await salida_hasta(cliente, sid, "50 132")


async def test_detecta_url_de_vite(cliente):
    sid = await abrir(cliente, r'printf "  Local:   http://localhost:5173/\n"')
    params = await cliente.esperar_evento("sesion.url", lambda p: p["sesion_id"] == sid)
    assert params["url"] == "http://127.0.0.1:5173/"


async def test_url_se_emite_una_sola_vez(cliente):
    sid = await abrir(
        cliente, r'printf "http://localhost:3000/\nhttp://127.0.0.1:3000\nhttp://0.0.0.0:3001\n"'
    )
    primera = await cliente.esperar_evento("sesion.url", lambda p: p["sesion_id"] == sid)
    segunda = await cliente.esperar_evento("sesion.url", lambda p: p["sesion_id"] == sid)
    assert primera["url"] == "http://127.0.0.1:3000/"
    assert segunda["url"] == "http://127.0.0.1:3001/"
    await terminada(cliente, sid)
    with pytest.raises(TimeoutError):
        await cliente.esperar_evento("sesion.url", lambda p: p["sesion_id"] == sid, tiempo=0.3)


def test_detector_url_partida_en_dos_trozos():
    d = DetectorUrls()
    assert d.alimentar(b"Local: http://local") == []
    assert d.alimentar(b"host:5173/ listo\n") == ["http://127.0.0.1:5173/"]
    assert d.alimentar(b"otra vez http://localhost:5173/\n") == []


def test_detector_no_emite_puerto_truncado():
    d = DetectorUrls()
    assert d.alimentar(b"http://localhost:51") == []
    assert d.alimentar(b"73/\n") == ["http://127.0.0.1:5173/"]


def test_detector_puerto_al_final_se_emite_al_terminar():
    d = DetectorUrls()
    assert d.alimentar(b"http://[::1]:4000") == []
    assert d.terminar() == ["http://127.0.0.1:4000/"]


def test_historial_conserva_los_ultimos_bytes():
    h = Historial(capacidad=10)
    h.agregar(b"abcdef")
    h.agregar(b"ghijklmn")
    assert h.contenido() == b"efghijklmn"
    h.agregar(b"x" * 50)
    assert h.contenido() == b"x" * 10


async def test_sesion_sobrevive_a_la_desconexion(cliente):
    sid = await abrir(cliente, "for i in 1 2 3; do echo l$i; sleep 0.3; done")
    await cliente.reconectar()
    await asyncio.sleep(1.5)
    listado = (await cliente.llamar("sesiones.listar"))["sesiones"]
    assert sid in [s["sesion_id"] for s in listado]
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    historial = base64.b64decode(r["historial_b64"]).decode()
    assert all(f"l{i}" in historial for i in (1, 2, 3))
    assert r["viva"] is False and r["codigo_salida"] == 0


async def test_adjuntar_recibe_salida_nueva(cliente):
    sid = await abrir(cliente, "sleep 0.5; echo tarde")
    await cliente.reconectar()
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    assert r["viva"] is True and r["codigo_salida"] is None
    await salida_hasta(cliente, sid, "tarde")
    assert await terminada(cliente, sid) == 0


async def test_historial_acotado(cliente):
    sid = await abrir(cliente, "head -c 1000000 /dev/zero | tr '\\0' a")
    await terminada(cliente, sid, tiempo=15)
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    historial = base64.b64decode(r["historial_b64"])
    assert len(historial) <= 262144
    assert historial.rstrip(b"\r\n").endswith(b"a")


async def test_cliente_lento_recibe_desincronizada(crear_puente, crear_cliente):
    servidor = await crear_puente(max_cola_eventos=5)
    cliente = await crear_cliente(servidor)
    sid = await abrir(cliente, "head -c 20000000 /dev/zero | tr '\\0' a")
    # El cliente no lee del socket hasta que el proceso ha terminado: los búferes
    # TCP se llenan, la escritura del servidor se atasca y su cola de eventos se llena.
    cliente._ws.transport.pause_reading()
    # (la respuesta de «listar» también quedaría atascada: se observa el servidor)
    await asyncio.wait_for(servidor.sesiones._sesiones[sid].terminada.wait(), 30)
    cliente._ws.transport.resume_reading()
    await cliente.esperar_evento("sesion.desincronizada", lambda p: p["sesion_id"] == sid)
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    historial = base64.b64decode(r["historial_b64"])
    assert 0 < len(historial) <= 262144
    assert historial.rstrip(b"\r\n").endswith(b"a")


async def test_cwd_con_tildes(cliente, puente):
    (puente.config.raiz / "mi proyecto" / "ñandú").mkdir(parents=True)
    sid = await abrir(cliente, "pwd", cwd="mi proyecto/ñandú")
    salida = await salida_hasta(cliente, sid, "ñandú")
    assert salida.strip().endswith("mi proyecto/ñandú")


async def test_cwd_inexistente_y_archivo(cliente, puente):
    (puente.config.raiz / "f.txt").write_text("x")
    with pytest.raises(ErrorRemoto) as e:
        await abrir(cliente, "pwd", cwd="no-existe")
    assert e.value.codigo == "NO_EXISTE"
    with pytest.raises(ErrorRemoto) as e:
        await abrir(cliente, "pwd", cwd="f.txt")
    assert e.value.codigo == "NO_ES_CARPETA"
    with pytest.raises(ErrorRemoto) as e:
        await abrir(cliente, "pwd", cwd="../fuera")
    assert e.value.codigo == "RUTA_INVALIDA"


async def test_wake_lock(cliente, tmp_path):
    # El wake lock lo tiene el puente mientras haya un cliente conectado o un proceso vivo.
    registro = tmp_path / "wakelock.log"
    sid = await abrir(cliente, "sleep 1")
    await asyncio.sleep(0.5)
    assert registro.read_text().split() == ["lock"]
    await terminada(cliente, sid)
    await asyncio.sleep(0.3)
    assert registro.read_text().split() == ["lock"]  # el cliente sigue conectado: no se suelta
    await cliente.cerrar()
    for _ in range(50):
        if registro.read_text().split() == ["lock", "unlock"]:
            break
        await asyncio.sleep(0.1)
    assert registro.read_text().split() == ["lock", "unlock"]


async def test_limite_de_sesiones(cliente):
    ids = [await abrir(cliente, "sleep 30") for _ in range(20)]
    with pytest.raises(ErrorRemoto) as e:
        await abrir(cliente, "sleep 30")
    assert e.value.codigo == "DEMASIADAS_SESIONES"
    for sid in ids:
        await cliente.llamar("sesiones.senal", sesion_id=sid, senal="KILL")


async def test_al_abrir_la_21_se_descarta_la_terminada_mas_antigua(cliente):
    primera = await abrir(cliente, "true")
    await terminada(cliente, primera)
    otras = [await abrir(cliente, "sleep 30") for _ in range(19)]
    nueva = await abrir(cliente, "sleep 30")
    ids = [s["sesion_id"] for s in (await cliente.llamar("sesiones.listar"))["sesiones"]]
    assert primera not in ids and nueva in ids and len(ids) == 20
    for sid in [*otras, nueva]:
        await cliente.llamar("sesiones.senal", sesion_id=sid, senal="KILL")


async def test_sesion_inexistente(cliente):
    for metodo, extra in [
        ("sesiones.escribir", {"datos_b64": ""}),
        ("sesiones.adjuntar", {}),
        ("sesiones.redimensionar", {"columnas": 80, "filas": 24}),
        ("sesiones.senal", {"senal": "INT"}),
        ("sesiones.cerrar", {}),
    ]:
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar(metodo, sesion_id="nope", **extra)
        assert e.value.codigo == "SESION_NO_EXISTE", metodo


async def test_params_invalidos(cliente):
    for params in [
        {"tipo": "otra"},
        {"tipo": "proceso"},  # falta comando
        {"tipo": "terminal", "columnas": 0},
        {"tipo": "terminal", "filas": "x"},
    ]:
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar("sesiones.abrir", **params)
        assert e.value.codigo == "PARAMS_INVALIDOS", params


async def test_cerrar_termina_y_quita_de_la_lista(cliente):
    sid = await abrir(cliente, "sleep 30")
    assert await cliente.llamar("sesiones.cerrar", sesion_id=sid) == {}
    ids = [s["sesion_id"] for s in (await cliente.llamar("sesiones.listar"))["sesiones"]]
    assert sid not in ids


async def test_cerrar_mata_con_kill_si_ignora_term(cliente):
    sid = await abrir(cliente, "trap '' TERM; sleep 30")
    await asyncio.sleep(0.3)
    inicio = asyncio.get_running_loop().time()
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)
    assert 1.5 < asyncio.get_running_loop().time() - inicio < 4


async def test_listar_campos_y_sin_env_extra(cliente, puente):
    sid = puente.sesiones.abrir(
        "proceso", "echo $SECRETO_X; sleep 30", puente.config.raiz, env_extra={"SECRETO_X": "valor-secreto"}
    )
    listado = (await cliente.llamar("sesiones.listar"))["sesiones"]
    s = next(s for s in listado if s["sesion_id"] == sid)
    assert set(s) == {"sesion_id", "tipo", "comando", "cwd", "viva", "codigo_salida", "creada", "urls"}
    assert s["tipo"] == "proceso" and s["viva"] is True and s["cwd"] == ""
    assert "valor-secreto" not in str(listado)
    await asyncio.sleep(0.5)
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    assert "valor-secreto" in base64.b64decode(r["historial_b64"]).decode()  # el entorno sí llega
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)


async def test_entorno_term_y_colorterm(cliente):
    sid = await abrir(cliente, 'echo "$TERM/$COLORTERM"')
    await salida_hasta(cliente, sid, "xterm-256color/truecolor")


async def test_abrir_con_conexion_recibe_desde_el_primer_byte(cliente, puente):
    # La conexión del servidor es la que atiende al cliente; se obtiene vía un manejador.
    capturada = []

    async def captura(params, conexion):
        capturada.append(conexion)
        return {}

    puente.enrutador.registrar("prueba.captura", captura)
    await cliente.llamar("prueba.captura")
    sid = puente.sesiones.abrir("proceso", "echo primero", puente.config.raiz, conexion=capturada[0])
    await salida_hasta(cliente, sid, "primero")
    assert await terminada(cliente, sid) == 0


async def test_detener_mata_los_procesos(crear_puente, crear_cliente, tmp_path):
    servidor = await crear_puente()
    cliente = await crear_cliente(servidor)
    marca = tmp_path / "pid"
    sid = await abrir(cliente, f"echo $$ > {marca}; sleep 30")
    for _ in range(50):
        if marca.exists() and marca.read_text().strip():
            break
        await asyncio.sleep(0.1)
    pid = int(marca.read_text())
    await servidor.detener()
    with pytest.raises(ProcessLookupError):
        os.kill(pid, 0)
    assert sid


# --- Correcciones de revisión ---------------------------------------------


async def test_el_maestro_del_pty_no_se_hereda(cliente):
    a = await abrir(cliente, "sleep 30")
    b = await abrir(cliente, "ls /proc/self/fd")
    salida = await salida_hasta(cliente, b, "0")
    await terminada(cliente, b)
    fds = set(salida.split())
    assert fds <= {"0", "1", "2", "3"}, fds  # 3 = el descriptor que abre ls
    await cliente.llamar("sesiones.senal", sesion_id=a, senal="KILL")


class ConexionFalsa:
    def __init__(self):
        self.eventos: list[tuple[str, dict]] = []
        self.al_cerrar: list = []

    def emitir_ya(self, evento, params):
        self.eventos.append((evento, params))
        return True

    async def emitir(self, evento, params):
        return self.emitir_ya(evento, params)


async def test_adjuntar_desde_conexion_enganchada_no_duplica_salida(puente):
    falsa = ConexionFalsa()
    gestor = puente.sesiones
    sid = gestor.abrir("proceso", "seq 1 30000", puente.config.raiz, conexion=falsa)
    s = gestor._sesiones[sid]
    capturas = []
    for _ in range(40):
        await asyncio.sleep(0.002)
        if s.viva:
            gestor._leer(s)  # lectura justo antes de adjuntar, sin ceder el control
        r = await gestor._m_adjuntar({"sesion_id": sid}, falsa)
        capturas.append((base64.b64decode(r["historial_b64"]), len(falsa.eventos)))
    await asyncio.wait_for(s.terminada.wait(), 10)
    await asyncio.sleep(0.1)

    def salidas(desde):
        return b"".join(
            base64.b64decode(p["datos_b64"])
            for ev, p in falsa.eventos[desde:]
            if ev == "sesion.salida"
        )

    total = salidas(0)
    assert b"30000" in total
    for historial, indice in capturas:
        assert historial + salidas(indice) == total


async def _vivo(pid: int) -> bool:
    try:
        with open(f"/proc/{pid}/stat") as f:
            return f.read().rsplit(")", 1)[1].split()[0] != "Z"
    except FileNotFoundError:
        return False


async def _lanzar_trabajo_en_segundo_plano(cliente, tmp_path) -> tuple[str, int]:
    marca = tmp_path / "bgpid"
    sid = await abrir(cliente, tipo="terminal")
    orden = f"sleep 1000 & echo $! > {marca}\n"
    await cliente.llamar(
        "sesiones.escribir", sesion_id=sid, datos_b64=base64.b64encode(orden.encode()).decode()
    )
    for _ in range(50):
        if marca.exists() and marca.read_text().strip():
            break
        await asyncio.sleep(0.1)
    pid = int(marca.read_text())
    assert await _vivo(pid)
    return sid, pid


async def test_cerrar_mata_los_trabajos_en_segundo_plano(cliente, tmp_path):
    sid, pid = await _lanzar_trabajo_en_segundo_plano(cliente, tmp_path)
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)
    await asyncio.sleep(0.2)
    assert not await _vivo(pid)


async def test_detener_mata_los_trabajos_en_segundo_plano(crear_puente, crear_cliente, tmp_path):
    servidor = await crear_puente()
    cliente = await crear_cliente(servidor)
    _, pid = await _lanzar_trabajo_en_segundo_plano(cliente, tmp_path)
    await servidor.detener()
    await asyncio.sleep(0.2)
    assert not await _vivo(pid)


async def test_urls_sobreviven_a_la_reconexion(cliente):
    sid = await abrir(cliente, r'printf "Local: http://localhost:5173/\n"; sleep 0.3')
    await cliente.reconectar()  # nadie enganchado cuando se detecta la URL
    await asyncio.sleep(0.8)
    r = await cliente.llamar("sesiones.adjuntar", sesion_id=sid)
    assert r["urls"] == ["http://127.0.0.1:5173/"]
    entrada = next(s for s in (await cliente.llamar("sesiones.listar"))["sesiones"] if s["sesion_id"] == sid)
    assert entrada["urls"] == ["http://127.0.0.1:5173/"]


def test_detector_escape_ansi_partido_entre_trozos():
    d = DetectorUrls()
    assert d.alimentar(b"  Local:   http://localhost:\x1b[1") == []
    assert d.alimentar(b"m5173\x1b[22m/\n") == ["http://127.0.0.1:5173/"]


def test_detector_utf8_partido_dentro_de_un_caracter():
    d = DetectorUrls()
    datos = "\x1b[32mñ http://localhost:8080/\n".encode()
    assert datos[5:7] == "ñ".encode()
    assert d.alimentar(datos[:6]) == []  # corta en mitad de «ñ»
    assert d.alimentar(datos[6:]) == ["http://127.0.0.1:8080/"]


async def test_aviso_desincronizada_pendiente_no_sobrevive_a_cerrar(crear_puente, crear_cliente):
    servidor = await crear_puente(max_cola_eventos=5)
    cliente = await crear_cliente(servidor)
    sid = await abrir(cliente, "head -c 20000000 /dev/zero | tr '\\0' a")
    cliente._ws.transport.pause_reading()
    gestor = servidor.sesiones
    await asyncio.wait_for(gestor._sesiones[sid].terminada.wait(), 30)
    await asyncio.sleep(0.3)
    assert gestor._tareas, "debería haber un aviso pendiente"
    await gestor._m_cerrar({"sesion_id": sid}, None)
    await asyncio.sleep(0.3)
    assert not gestor._tareas
    cliente._ws.transport.resume_reading()
    await cliente.cerrar()
    await asyncio.sleep(0.2)
    assert not gestor._tareas


async def test_el_hijo_restaura_las_senales_ignoradas(cliente):
    sid = await abrir(cliente, "grep SigIgn /proc/self/status")
    salida = await salida_hasta(cliente, sid, "SigIgn")
    await terminada(cliente, sid)
    ignoradas = int(salida.split("SigIgn:")[1].split()[0], 16)
    assert ignoradas & 0x1000000 == 0  # SIGXFSZ
    assert ignoradas & 0x1000 == 0  # SIGPIPE


def test_detector_secuencias_esc_completas_no_ocultan_la_url():
    for prefijo, sufijo in [("\x1b(B", ""), ("\x1b7", "\x1b8"), ("\x1b=", "\x1b>")]:
        d = DetectorUrls()
        datos = f"{prefijo}  Local:   http://localhost:5173/{sufijo}\n".encode()
        assert d.alimentar(datos) == ["http://127.0.0.1:5173/"], prefijo


def test_detector_url_tras_esc_completa_se_halla_al_terminar():
    d = DetectorUrls()
    assert d.alimentar(b"\x1b(B ir a http://localhost:4000") == []  # puerto al final: se aplaza
    assert d.terminar() == ["http://127.0.0.1:4000/"]


def test_detector_esc_al_final_del_trozo_y_resto_en_el_siguiente():
    d = DetectorUrls()
    assert d.alimentar(b"Local: \x1b") == []
    assert d.alimentar(b"(B http://localhost:5173/\n") == ["http://127.0.0.1:5173/"]


async def test_url_tras_secuencia_esc_en_proceso_real(cliente):
    sid = await abrir(cliente, r"printf '\033(B  Local:   http://localhost:5173/\n'")
    params = await cliente.esperar_evento("sesion.url", lambda p: p["sesion_id"] == sid)
    assert params["url"] == "http://127.0.0.1:5173/"


async def test_cerrar_sesion_terminada_no_escanea_ni_senala_pids_ajenos(cliente, puente, monkeypatch):
    sid = await abrir(cliente, "true")
    await terminada(cliente, sid)
    senales = []
    monkeypatch.setattr(os, "kill", lambda pid, sig: senales.append((pid, sig)))
    monkeypatch.setattr(puente.sesiones, "_miembros", lambda lider: [999991, 999992])
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)
    assert senales == []


def _b64(texto: str) -> str:
    return base64.b64encode(texto.encode()).decode()


async def test_terminal_activa_venv(cliente, puente):
    activar = puente.config.raiz / "py" / ".venv" / "bin" / "activate"
    activar.parent.mkdir(parents=True)
    activar.write_text("export PRUEBA_VENV=activado\n")
    sid = await abrir(cliente, tipo="terminal", cwd="py", activar_venv=True)
    await cliente.llamar("sesiones.escribir", sesion_id=sid, datos_b64=_b64("echo valor=$PRUEBA_VENV\n"))
    salida = await salida_hasta(cliente, sid, "valor=activado")
    assert "source .venv/bin/activate" in salida
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)


async def test_terminal_sin_venv_no_escribe(cliente, puente):
    (puente.config.raiz / "sin").mkdir(parents=True)
    sid = await abrir(cliente, tipo="terminal", cwd="sin", activar_venv=True)
    await cliente.llamar("sesiones.escribir", sesion_id=sid, datos_b64=_b64("echo fin-$((2+2))\n"))
    salida = await salida_hasta(cliente, sid, "fin-4")
    assert "activate" not in salida
    await cliente.llamar("sesiones.cerrar", sesion_id=sid)


async def test_sesion_lleva_variables_de_uv(cliente):
    sid = await abrir(cliente, 'echo "uv=$UV_PYTHON_DOWNLOADS/$UV_PYTHON_PREFERENCE"')
    await salida_hasta(cliente, sid, "uv=never/only-system")


async def test_variables_de_uv_respetan_las_del_usuario(monkeypatch, crear_puente, crear_cliente):
    monkeypatch.setenv("UV_PYTHON_DOWNLOADS", "manual")
    cliente = await crear_cliente(await crear_puente())
    sid = await abrir(cliente, 'echo "uv=$UV_PYTHON_DOWNLOADS"')
    await salida_hasta(cliente, sid, "uv=manual")
