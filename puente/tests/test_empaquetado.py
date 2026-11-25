import asyncio
import base64
import json
import os
import signal
import subprocess
import sys
import zipfile
from pathlib import Path

import pytest
from websockets.asyncio.client import connect
from puente import VERSION

RAIZ_PUENTE = Path(__file__).resolve().parent.parent


@pytest.fixture(scope="session")
def pyz(tmp_path_factory) -> Path:
    destino = tmp_path_factory.mktemp("dist") / "puente.pyz"
    subprocess.run(
        [sys.executable, str(RAIZ_PUENTE / "tools" / "empaquetar.py"), "--salida", str(destino)],
        check=True,
    )
    return destino


def test_pyz_version(pyz):
    r = subprocess.run([sys.executable, str(pyz), "--version"], capture_output=True, text=True)
    assert r.returncode == 0
    assert r.stdout.strip() == f"puente {VERSION}"


def test_pyz_pequeno(pyz):
    assert pyz.stat().st_size < 200 * 1024


def test_pyz_contenido(pyz):
    with pyz.open("rb") as f:
        assert f.readline().strip() == b"#!/usr/bin/env python3"
    nombres = zipfile.ZipFile(pyz).namelist()
    assert "puente/__main__.py" in nombres
    assert not [n for n in nombres if "__pycache__" in n or n.endswith(".pyc")]
    assert not [n for n in nombres if "tests" in n.split("/")]


async def test_pyz_de_punta_a_punta(pyz, tmp_path):
    token = tmp_path / "token"
    token.write_text("secreto-e2e\n")
    token.chmod(0o600)
    hogar = tmp_path / "hogar_e2e"
    hogar.mkdir()
    raiz = tmp_path / "raiz"
    estado = tmp_path / "estado"
    entorno = {k: v for k, v in os.environ.items() if k != "PYTHONPATH"}
    entorno["HOME"] = str(hogar)
    proc = subprocess.Popen(
        [
            sys.executable, str(pyz), "--puerto", "0", "--token-archivo", str(token),
            "--raiz", str(raiz), "--dir-estado", str(estado),
        ],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, env=entorno,
    )
    try:
        linea = await asyncio.to_thread(proc.stdout.readline)
        assert "escuchando en 127.0.0.1:" in linea, linea
        puerto = int(linea.strip().rsplit(":", 1)[1])
        cabeceras = {"Authorization": "Bearer secreto-e2e"}
        async with connect(f"ws://127.0.0.1:{puerto}", additional_headers=cabeceras) as ws:
            contador = 0
            eventos = []

            async def llamar(metodo, **params):
                nonlocal contador
                contador += 1
                await ws.send(json.dumps({"id": contador, "metodo": metodo, "params": params}))
                while True:
                    msg = json.loads(await asyncio.wait_for(ws.recv(), 10))
                    if msg.get("id") == contador:
                        assert "error" not in msg, msg
                        return msg["resultado"]
                    eventos.append(msg)

            info = await llamar("puente.info")
            assert info["version"] == VERSION
            await llamar("archivos.crear", ruta="a.txt", tipo="archivo")
            await llamar("archivos.escribir", ruta="a.txt", contenido="hola")
            assert (await llamar("archivos.leer", ruta="a.txt"))["contenido"] == "hola"
            sid = (await llamar("sesiones.abrir", tipo="terminal"))["sesion_id"]
            # "o''k" evita que el eco de lo tecleado cuente como la salida de «echo ok».
            orden = base64.b64encode(b"echo o''k\n").decode()
            await llamar("sesiones.escribir", sesion_id=sid, datos_b64=orden)
            salida = b""

            def acumular(ev):
                nonlocal salida
                if ev.get("evento") == "sesion.salida" and ev["params"]["sesion_id"] == sid:
                    salida += base64.b64decode(ev["params"]["datos_b64"])

            for ev in eventos:
                acumular(ev)
            while b"\rok\r\n" not in salida:
                acumular(json.loads(await asyncio.wait_for(ws.recv(), 10)))
        proc.send_signal(signal.SIGTERM)
        assert await asyncio.to_thread(proc.wait, 5) == 0
    finally:
        if proc.poll() is None:
            proc.kill()
            proc.wait()
        proc.stdout.close()
        proc.stderr.close()
