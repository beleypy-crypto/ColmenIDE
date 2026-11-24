"""Análisis puro de ``git status --porcelain=v2 --branch -z``."""

from puente.git import parsear_estado


def _z(*campos: str) -> bytes:
    return "".join(c + "\0" for c in campos).encode("utf-8")


def test_rama_upstream_y_ab():
    r = parsear_estado(
        _z(
            "# branch.oid abc",
            "# branch.head main",
            "# branch.upstream origin/main",
            "# branch.ab +2 -1",
        )
    )
    assert r["rama"] == "main"
    assert r["commit"] == "abc"
    assert r["upstream"] == "origin/main"
    assert (r["adelante"], r["atras"]) == (2, 1)
    assert r["cambios"] == []


def test_modificado_y_preparado():
    r = parsear_estado(
        _z(
            "# branch.oid abc",
            "# branch.head main",
            "1 M. N... 100644 100644 100644 h1 h2 a.py",
            "1 .M N... 100644 100644 100644 h1 h1 b.py",
        )
    )
    a, b = r["cambios"]
    assert a == {
        "ruta": "a.py",
        "original": None,
        "indice": "M",
        "arbol": ".",
        "conflicto": False,
        "sin_seguimiento": False,
    }
    assert (b["indice"], b["arbol"]) == (".", "M")
    assert r["upstream"] is None and (r["adelante"], r["atras"]) == (0, 0)


def test_renombrado():
    r = parsear_estado(
        _z("2 R. N... 100644 100644 100644 h1 h2 R100 nuevo.py", "viejo.py")
    )
    (c,) = r["cambios"]
    assert c["ruta"] == "nuevo.py" and c["original"] == "viejo.py"
    assert c["indice"] == "R"


def test_ruta_con_espacios():
    r = parsear_estado(_z("1 A. N... 000000 100644 100644 h1 h2 mi archivo.py"))
    assert r["cambios"][0]["ruta"] == "mi archivo.py"


def test_conflicto():
    r = parsear_estado(
        _z("u UU N... 100644 100644 100644 100644 h1 h2 h3 conflicto.py")
    )
    (c,) = r["cambios"]
    assert c["conflicto"] is True and c["ruta"] == "conflicto.py"
    assert (c["indice"], c["arbol"]) == ("U", "U")


def test_sin_seguimiento_con_tildes():
    r = parsear_estado(_z("? ñandú.py"))
    (c,) = r["cambios"]
    assert c["sin_seguimiento"] is True and c["ruta"] == "ñandú.py"
    assert c["conflicto"] is False and c["original"] is None


def test_detached_e_inicial():
    r = parsear_estado(_z("# branch.oid (initial)", "# branch.head (detached)"))
    assert r["commit"] is None and r["rama"] is None


def test_ignorados_se_omiten():
    r = parsear_estado(_z("! basura.pyc", "? x.py"))
    assert [c["ruta"] for c in r["cambios"]] == ["x.py"]
