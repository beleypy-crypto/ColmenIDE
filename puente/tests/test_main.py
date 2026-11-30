import os
import signal
import socket
import subprocess
import sys
from pathlib import Path

from websockets.sync.client import connect
from puente import VERSION

SRC = str(Path(__file__).resolve().parent.parent / "src")


def ejecutar(*args, **kw):
    entorno = {**os.environ, "PYTHONPATH": SRC}
    return subprocess.Popen(
        [sys.executable, "-m", "puente", *args],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        env=entorno,
        **kw,
    )


def token(tmp_path, modo=0o600, contenido="secreto\n"):
    ruta = tmp_path / "token"
    ruta.write_text(contenido)
    ruta.chmod(modo)
    return ruta


def test_version():
    p = ejecutar("--version")
    salida, _ = p.communicate(timeout=10)
    assert salida.strip() == f"puente {VERSION}" and p.returncode == 0


def test_sin_argumentos_es_2():
    p = ejecutar()
    p.communicate(timeout=10)
    assert p.returncode == 2


def test_token_con_permisos_abiertos(tmp_path):
    p = ejecutar("--token-archivo", str(token(tmp_path, 0o644)), "--puerto", "0")
    p.communicate(timeout=10)
    assert p.returncode == 4


def test_token_inexistente(tmp_path):
    p = ejecutar("--token-archivo", str(tmp_path / "nada"), "--puerto", "0")
    p.communicate(timeout=10)
    assert p.returncode == 4


def test_token_vacio(tmp_path):
    p = ejecutar("--token-archivo", str(token(tmp_path, contenido="\n")), "--puerto", "0")
    p.communicate(timeout=10)
    assert p.returncode == 4


def test_puerto_ocupado(tmp_path):
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        s.listen()
        puerto = s.getsockname()[1]
        p = ejecutar("--token-archivo", str(token(tmp_path)), "--puerto", str(puerto))
        p.communicate(timeout=10)
    assert p.returncode == 3


def test_arranca_y_responde(tmp_path):
    p = ejecutar(
        "--token-archivo", str(token(tmp_path)),
        "--puerto", "0",
        "--raiz", str(tmp_path / "raiz"),
        "--dir-estado", str(tmp_path / "estado"),
    )
    try:
        linea = p.stdout.readline()
        assert linea.startswith(f"puente {VERSION} escuchando en 127.0.0.1:")
        puerto = int(linea.rsplit(":", 1)[1])
        with connect(
            f"ws://127.0.0.1:{puerto}",
            additional_headers={"Authorization": "Bearer secreto"},
        ) as ws:
            ws.send('{"id": 1, "metodo": "puente.info", "params": {}}')
            assert f'"version": "{VERSION}"' in ws.recv(timeout=5)
        p.send_signal(signal.SIGTERM)
        assert p.wait(timeout=10) == 0
    finally:
        if p.poll() is None:
            p.kill()
        p.stdout.close()
        p.stderr.close()


def test_pid_y_registro_de_arranque(tmp_path):
    estado = tmp_path / "estado"
    p = ejecutar(
        "--token-archivo", str(token(tmp_path)),
        "--puerto", "0",
        "--raiz", str(tmp_path / "raiz"),
        "--dir-estado", str(estado),
    )
    try:
        p.stdout.readline()
        archivo = estado / "puente.pid"
        assert int(archivo.read_text()) == p.pid
        assert archivo.stat().st_mode & 0o777 == 0o600
        p.send_signal(signal.SIGTERM)
        assert p.wait(timeout=10) == 0
        assert not archivo.exists()
        err = p.stderr.read()
        assert "INFO" in err and f"puente {VERSION} iniciado" in err
        assert "secreto" not in err
    finally:
        if p.poll() is None:
            p.kill()
        p.stdout.close()
        p.stderr.close()


def test_no_borra_el_pid_de_otro_proceso(tmp_path):
    from puente.__main__ import _quitar_pid

    (tmp_path / "puente.pid").write_text("999999\n")
    _quitar_pid(tmp_path)
    assert (tmp_path / "puente.pid").exists()
    (tmp_path / "puente.pid").write_text(f"{os.getpid()}\n")
    _quitar_pid(tmp_path)
    assert not (tmp_path / "puente.pid").exists()


def test_con_reposo_el_puente_se_apaga_solo_y_sale_con_0(tmp_path):
    estado = tmp_path / "estado"
    p = ejecutar(
        "--token-archivo", str(token(tmp_path)), "--puerto", "0", "--raiz", str(tmp_path / "raiz"),
        "--dir-estado", str(estado), "--reposo", "0.5",
    )
    salida, errores = p.communicate(timeout=15)
    assert p.returncode == 0, errores
    assert "Reposo" in errores
    assert not (estado / "puente.pid").exists()


def test_sin_reposo_sigue_en_marcha(tmp_path):
    p = ejecutar("--token-archivo", str(token(tmp_path)), "--puerto", "0", "--raiz", str(tmp_path / "raiz"), "--dir-estado", str(tmp_path / "estado"))
    try:
        p.wait(timeout=2)
        raise AssertionError("se apagó solo sin tener --reposo")
    except subprocess.TimeoutExpired:
        pass
    finally:
        p.send_signal(signal.SIGTERM)
        p.communicate(timeout=10)
