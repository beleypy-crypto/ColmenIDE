"""Pruebas de ``archivos.buscar``, ``archivos.indice`` y ``archivos.reemplazar``."""

import os

import pytest

from conftest import ErrorRemoto


def escribir(puente, ruta: str, contenido: str | bytes) -> None:
    destino = puente.config.raiz / ruta
    destino.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(contenido, bytes):
        destino.write_bytes(contenido)
    else:
        destino.write_text(contenido, encoding="utf-8")


async def codigo(coro) -> str:
    with pytest.raises(ErrorRemoto) as e:
        await coro
    return e.value.codigo


async def test_buscar_encuentra_con_columna_utf16(cliente, puente):
    escribir(puente, "demo/main.py", "import os\n😀 x = hola\n")
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto="hola")
    assert r == {
        "resultados": [{"ruta": "demo/main.py", "linea": 1, "columna": 7, "largo": 4, "texto": "😀 x = hola"}],
        "truncado": False,
    }


async def test_buscar_mayusculas_y_palabra(cliente, puente):
    escribir(puente, "demo/a.py", "Hola hola holas\n")
    todos = await cliente.llamar("archivos.buscar", ruta="demo", texto="hola")
    assert [x["columna"] for x in todos["resultados"]] == [0, 5, 10]
    exactos = await cliente.llamar("archivos.buscar", ruta="demo", texto="hola", mayusculas=True)
    assert [x["columna"] for x in exactos["resultados"]] == [5, 10]
    palabra = await cliente.llamar("archivos.buscar", ruta="demo", texto="hola", palabra=True)
    assert [x["columna"] for x in palabra["resultados"]] == [0, 5]


async def test_buscar_regex(cliente, puente):
    escribir(puente, "demo/a.py", "def uno():\n    pass\ndef dos():\n")
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto=r"def (\w+)", regex=True)
    assert [(x["linea"], x["largo"]) for x in r["resultados"]] == [(0, 7), (2, 7)]


async def test_regex_invalida(cliente, puente):
    escribir(puente, "demo/a.py", "x\n")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.buscar", ruta="demo", texto="(", regex=True)
    assert e.value.codigo == "PARAMS_INVALIDOS"
    assert "expresión regular" in e.value.mensaje


async def test_texto_vacio_es_invalido(cliente, puente):
    escribir(puente, "demo/a.py", "x\n")
    assert await codigo(cliente.llamar("archivos.buscar", ruta="demo", texto="")) == "PARAMS_INVALIDOS"


async def test_buscar_salta_ignoradas_binarios_grandes_y_enlaces(cliente, puente, tmp_path):
    escribir(puente, "demo/si.py", "clave\n")
    escribir(puente, "demo/.venv/lib/x.py", "clave\n")
    escribir(puente, "demo/node_modules/m.js", "clave\n")
    escribir(puente, "demo/__pycache__/c.py", "clave\n")
    escribir(puente, "demo/bin.dat", b"clave\x00\x01")
    escribir(puente, "demo/latin.txt", "clave ñ".encode("latin-1"))
    escribir(puente, "demo/grande.txt", "clave\n" + "x" * (1024 * 1024 + 10))
    fuera = tmp_path / "fuera"
    fuera.mkdir()
    (fuera / "f.py").write_text("clave\n")
    os.symlink(fuera, puente.config.raiz / "demo" / "enlace")
    os.symlink(fuera / "f.py", puente.config.raiz / "demo" / "enlace.py")
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto="clave")
    assert [x["ruta"] for x in r["resultados"]] == ["demo/si.py"]


async def test_buscar_limite_y_truncado(cliente, puente):
    escribir(puente, "demo/a.txt", "x\n" * 10)
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto="x", limite=3)
    assert len(r["resultados"]) == 3
    assert r["truncado"] is True


async def test_texto_largo_se_recorta(cliente, puente):
    escribir(puente, "demo/a.txt", "y" * 500 + "x\n")
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto="x")
    assert len(r["resultados"][0]["texto"]) == 200
    assert r["resultados"][0]["columna"] == 500


async def test_buscar_ordena_por_ruta(cliente, puente):
    escribir(puente, "demo/b.py", "z\n")
    escribir(puente, "demo/a/c.py", "z\n")
    escribir(puente, "demo/a.py", "z\n")
    r = await cliente.llamar("archivos.buscar", ruta="demo", texto="z")
    assert [x["ruta"] for x in r["resultados"]] == ["demo/a.py", "demo/a/c.py", "demo/b.py"]


async def test_indice_ordenado_y_sin_ignoradas(cliente, puente):
    escribir(puente, "demo/main.py", "")
    escribir(puente, "demo/src/util.py", "")
    escribir(puente, "demo/.git/config", "")
    escribir(puente, "demo/target/x", "")
    escribir(puente, "demo/.env", "")
    r = await cliente.llamar("archivos.indice", ruta="demo")
    assert r == {"archivos": ["demo/.env", "demo/main.py", "demo/src/util.py"], "truncado": False}
    corto = await cliente.llamar("archivos.indice", ruta="demo", limite=1)
    assert corto == {"archivos": ["demo/.env"], "truncado": True}


async def test_indice_de_algo_que_no_es_carpeta(cliente, puente):
    escribir(puente, "demo/a.py", "")
    assert await codigo(cliente.llamar("archivos.indice", ruta="demo/a.py")) == "NO_ES_CARPETA"
    assert await codigo(cliente.llamar("archivos.indice", ruta="nada")) == "NO_EXISTE"


async def test_reemplazar_literal_y_regex(cliente, puente):
    escribir(puente, "demo/a.py", "hola mundo hola\n")
    escribir(puente, "demo/b.py", "def uno(): pass\n")
    r = await cliente.llamar("archivos.reemplazar", ruta="demo", texto="hola", reemplazo="a\\1$")
    assert r["total"] == 2
    assert [(x["ruta"], x["cambios"]) for x in r["archivos"]] == [("demo/a.py", 2)]
    assert (puente.config.raiz / "demo/a.py").read_text() == "a\\1$ mundo a\\1$\n"
    assert r["archivos"][0]["modificado"] == os.stat(puente.config.raiz / "demo/a.py").st_mtime_ns
    r = await cliente.llamar(
        "archivos.reemplazar", ruta="demo", texto=r"def (\w+)", reemplazo=r"def nuevo_\1", regex=True
    )
    assert r["total"] == 1
    assert (puente.config.raiz / "demo/b.py").read_text() == "def nuevo_uno(): pass\n"


async def test_reemplazar_conserva_permisos_y_no_toca_otros(cliente, puente):
    escribir(puente, "demo/run.sh", "echo viejo\n")
    escribir(puente, "demo/otro.txt", "nada\n")
    os.chmod(puente.config.raiz / "demo/run.sh", 0o755)
    antes = os.stat(puente.config.raiz / "demo/otro.txt").st_mtime_ns
    await cliente.llamar("archivos.reemplazar", ruta="demo", texto="viejo", reemplazo="nuevo")
    assert os.stat(puente.config.raiz / "demo/run.sh").st_mode & 0o777 == 0o755
    assert os.stat(puente.config.raiz / "demo/otro.txt").st_mtime_ns == antes
    assert not [n for n in os.listdir(puente.config.raiz / "demo") if n.startswith(".puente-")]


async def test_reemplazar_palabra_y_mayusculas(cliente, puente):
    escribir(puente, "demo/a.py", "Hola hola holas\n")
    r = await cliente.llamar(
        "archivos.reemplazar", ruta="demo", texto="hola", reemplazo="x", palabra=True, mayusculas=True
    )
    assert r["total"] == 1
    assert (puente.config.raiz / "demo/a.py").read_text() == "Hola x holas\n"


async def test_ruta_fuera_de_la_raiz(cliente, puente):
    assert await codigo(cliente.llamar("archivos.buscar", ruta="../", texto="x")) == "RUTA_INVALIDA"
    assert await codigo(cliente.llamar("archivos.indice", ruta="/etc")) == "RUTA_INVALIDA"


async def test_reemplazar_va_linea_a_linea_como_la_busqueda(cliente, puente):
    # «\s+$» quita los espacios del final de cada línea; no debe comerse líneas vacías ni saltos.
    escribir(puente, "demo/a.py", "def f(a,  \r\n      b):\n    x = 1   \n\n\n    return x\n")
    b = await cliente.llamar("archivos.buscar", ruta="demo", texto=r"\s+$", regex=True)
    r = await cliente.llamar("archivos.reemplazar", ruta="demo", texto=r"\s+$", reemplazo="", regex=True)
    assert r["total"] == len(b["resultados"]) == 2
    assert (puente.config.raiz / "demo/a.py").read_bytes() == b"def f(a,\r\n      b):\n    x = 1\n\n\n    return x\n"
    r = await cliente.llamar("archivos.reemplazar", ruta="demo", texto=r",\s*", reemplazo=", ", regex=True)
    assert (puente.config.raiz / "demo/a.py").read_text().startswith("def f(a, \n")


async def test_errores_en_espanol(cliente, puente):
    escribir(puente, "demo/a.py", "x\n")
    for texto in (r"\p{L}", "(?<n>x)"):
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar("archivos.buscar", ruta="demo", texto=texto, regex=True)
        assert e.value.mensaje.startswith("La expresión regular no es válida")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.reemplazar", ruta="demo", texto="(x)", reemplazo=r"\2", regex=True)
    assert e.value.codigo == "PARAMS_INVALIDOS"
    assert e.value.mensaje.startswith("El reemplazo no es válido")
    assert "invalid" not in e.value.mensaje and "bad" not in e.value.mensaje
    # La sintaxis de Python con nombre funciona.
    r = await cliente.llamar("archivos.reemplazar", ruta="demo", texto=r"(?P<letra>x)", reemplazo=r"[\g<letra>]", regex=True)
    assert r["total"] == 1
    assert (puente.config.raiz / "demo/a.py").read_text() == "[x]\n"
