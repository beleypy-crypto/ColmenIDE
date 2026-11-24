import os

import pytest

from puente.protocolo import ErrorPuente
from puente.rutas import resolver


def test_rechaza_absoluta(tmp_path):
    with pytest.raises(ErrorPuente) as e:
        resolver(tmp_path, "/etc/passwd")
    assert e.value.codigo == "RUTA_INVALIDA"


@pytest.mark.parametrize("ruta", ["../x", "a/../../x", "a\0b"])
def test_rechaza_subir_fuera(tmp_path, ruta):
    with pytest.raises(ErrorPuente) as e:
        resolver(tmp_path, ruta)
    assert e.value.codigo == "RUTA_INVALIDA"


def test_acepta_normalizable(tmp_path):
    assert resolver(tmp_path, "a/../b") == tmp_path.resolve() / "b"


def test_vacia_es_la_raiz(tmp_path):
    assert resolver(tmp_path, "") == tmp_path.resolve()


def test_enlace_hacia_fuera(tmp_path):
    raiz = tmp_path / "raiz"
    raiz.mkdir()
    (tmp_path / "fuera").mkdir()
    os.symlink(tmp_path / "fuera", raiz / "e")
    with pytest.raises(ErrorPuente):
        resolver(raiz, "e")
    with pytest.raises(ErrorPuente):
        resolver(raiz, "e/x", seguir_enlace_final=False)
    assert resolver(raiz, "e", seguir_enlace_final=False) == raiz.resolve() / "e"
