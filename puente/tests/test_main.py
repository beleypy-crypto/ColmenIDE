import os
import signal
import socket
import subprocess
import sys
from pathlib import Path

from websockets.sync.client import connect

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
    assert salida.strip() == "puente 0.1.0" and p.returncode == 0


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
        assert linea.startswith("puente 0.1.0 escuchando en 127.0.0.1:")
        puerto = int(linea.rsplit(":", 1)[1])
        with connect(
            f"ws://127.0.0.1:{puerto}",
            additional_headers={"Authorization": "Bearer secreto"},
        ) as ws:
            ws.send('{"id": 1, "metodo": "puente.info", "params": {}}')
            assert '"version": "0.1.0"' in ws.recv(timeout=5)
        p.send_signal(signal.SIGTERM)
        assert p.wait(timeout=10) == 0
    finally:
        if p.poll() is None:
            p.kill()
        p.stdout.close()
        p.stderr.close()
