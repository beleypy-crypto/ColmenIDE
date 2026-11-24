"""Pruebas de la salida Android del logo de ColmenIDE."""
import math
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

import pytest

AQUI = Path(__file__).resolve().parent
ANDROID = "{http://schemas.android.com/apk/res/android}"


@pytest.fixture(scope="module")
def recursos(tmp_path_factory):
    svg = tmp_path_factory.mktemp("svg")
    res = tmp_path_factory.mktemp("res")
    subprocess.run([sys.executable, str(AQUI / "colmenide.py"), str(svg), "--android", str(res)], check=True)
    return res


def _vector(res, nombre):
    raiz = ET.parse(res / nombre).getroot()
    assert raiz.tag == "vector"
    return raiz


def _puntos(d):
    numeros = [float(n) for n in re.findall(r"-?\d+(?:\.\d+)?", d)]
    return list(zip(numeros[0::2], numeros[1::2]))


def test_vectores_de_108_unidades(recursos):
    for nombre in ("ic_launcher_primer_plano.xml", "ic_launcher_monocromo.xml"):
        raiz = _vector(recursos, nombre)
        assert raiz.get(f"{ANDROID}viewportWidth") == "108"
        assert raiz.get(f"{ANDROID}viewportHeight") == "108"


def test_monocromo_sin_trazos_y_con_huecos(recursos):
    raiz = _vector(recursos, "ic_launcher_monocromo.xml")
    rutas = raiz.findall("path")
    assert rutas, "sin paths"
    for ruta in rutas:
        assert ruta.get(f"{ANDROID}strokeWidth") is None
        assert ruta.get(f"{ANDROID}fillType") == "evenOdd"


def test_primer_plano_dentro_de_la_zona_segura(recursos):
    raiz = _vector(recursos, "ic_launcher_primer_plano.xml")
    for ruta in raiz.findall("path"):
        for x, y in _puntos(ruta.get(f"{ANDROID}pathData")):
            assert math.hypot(x - 54, y - 54) <= 33.0, (x, y)
