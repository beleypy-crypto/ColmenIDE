import base64
import os

import pytest

from conftest import ErrorRemoto


def raiz(puente):
    return puente.config.raiz


async def codigo(coro) -> str:
    with pytest.raises(ErrorRemoto) as e:
        await coro
    return e.value.codigo


async def test_listar_ordena_carpetas_primero(cliente):
    await cliente.llamar("archivos.crear", ruta="b.txt", tipo="archivo")
    await cliente.llamar("archivos.crear", ruta="A", tipo="carpeta")
    await cliente.llamar("archivos.crear", ruta="a.txt", tipo="archivo")
    await cliente.llamar("archivos.crear", ruta=".oculto", tipo="archivo")
    r = await cliente.llamar("archivos.listar", ruta="")
    assert [(e["nombre"], e["tipo"]) for e in r["entradas"]] == [
        ("A", "carpeta"),
        (".oculto", "archivo"),
        ("a.txt", "archivo"),
        ("b.txt", "archivo"),
    ]


async def test_escribir_y_leer_ida_y_vuelta(cliente):
    w = await cliente.llamar("archivos.escribir", ruta="x.txt", contenido="hola\n")
    r = await cliente.llamar("archivos.leer", ruta="x.txt")
    assert r == {"contenido": "hola\n", "codificacion": "utf-8", "modificado": w["modificado"]}
    w2 = await cliente.llamar(
        "archivos.escribir", ruta="x.txt", contenido="otro", modificado_esperado=w["modificado"]
    )
    assert (await cliente.llamar("archivos.leer", ruta="x.txt"))["contenido"] == "otro"
    assert isinstance(w2["modificado"], int)


async def test_ruta_con_tildes_y_espacios(cliente):
    ruta = "mi proyecto/ñandú 😀.py"
    await cliente.llamar("archivos.crear", ruta=ruta, tipo="archivo")
    await cliente.llamar("archivos.escribir", ruta=ruta, contenido="print('á')")
    assert (await cliente.llamar("archivos.leer", ruta=ruta))["contenido"] == "print('á')"
    r = await cliente.llamar("archivos.listar", ruta="mi proyecto")
    assert [e["nombre"] for e in r["entradas"]] == ["ñandú 😀.py"]


async def test_leer_binario_da_base64(cliente, puente):
    raiz(puente).joinpath("b.bin").write_bytes(b"\xff\x00")
    r = await cliente.llamar("archivos.leer", ruta="b.bin")
    assert r["codificacion"] == "base64"
    assert base64.b64decode(r["contenido"]) == b"\xff\x00"


async def test_escribir_base64(cliente, puente):
    await cliente.llamar(
        "archivos.escribir",
        ruta="b.bin",
        contenido=base64.b64encode(b"\xff\x00").decode(),
        codificacion="base64",
    )
    assert raiz(puente).joinpath("b.bin").read_bytes() == b"\xff\x00"


async def test_leer_grande_da_error(cliente, puente):
    raiz(puente).joinpath("g.bin").write_bytes(b"a" * (8 * 1024 * 1024 + 1))
    assert await codigo(cliente.llamar("archivos.leer", ruta="g.bin")) == "ARCHIVO_DEMASIADO_GRANDE"


async def test_leer_carpeta_y_faltante(cliente):
    await cliente.llamar("archivos.crear", ruta="d", tipo="carpeta")
    assert await codigo(cliente.llamar("archivos.leer", ruta="d")) == "ES_CARPETA"
    assert await codigo(cliente.llamar("archivos.leer", ruta="nada")) == "NO_EXISTE"


async def test_escribir_con_modificado_viejo_da_conflicto(cliente, puente):
    w = await cliente.llamar("archivos.escribir", ruta="x.txt", contenido="uno")
    archivo = raiz(puente) / "x.txt"
    archivo.write_text("de fuera")
    st = archivo.stat()
    os.utime(archivo, ns=(st.st_atime_ns, st.st_mtime_ns + 1_000_000_000))
    c = await codigo(
        cliente.llamar(
            "archivos.escribir", ruta="x.txt", contenido="mio", modificado_esperado=w["modificado"]
        )
    )
    assert c == "CONFLICTO"
    assert archivo.read_text() == "de fuera"
    assert [p.name for p in raiz(puente).iterdir()] == ["x.txt"]


async def test_escribir_esperado_sobre_inexistente_da_conflicto(cliente, puente):
    c = await codigo(
        cliente.llamar("archivos.escribir", ruta="n.txt", contenido="a", modificado_esperado=1)
    )
    assert c == "CONFLICTO"
    assert not (raiz(puente) / "n.txt").exists()


async def test_escribir_sin_carpeta_padre_da_no_existe(cliente):
    assert await codigo(cliente.llamar("archivos.escribir", ruta="no/x.txt", contenido="a")) == "NO_EXISTE"


async def test_escribir_conserva_permisos(cliente, puente):
    archivo = raiz(puente) / "s.sh"
    archivo.write_text("#!/bin/sh\n")
    archivo.chmod(0o755)
    await cliente.llamar("archivos.escribir", ruta="s.sh", contenido="echo\n")
    assert archivo.stat().st_mode & 0o777 == 0o755
    assert [p.name for p in raiz(puente).iterdir()] == ["s.sh"]


async def test_crear_existente_da_ya_existe(cliente):
    await cliente.llamar("archivos.crear", ruta="a/b/c.txt", tipo="archivo")
    assert await codigo(cliente.llamar("archivos.crear", ruta="a/b/c.txt", tipo="archivo")) == "YA_EXISTE"
    assert await codigo(cliente.llamar("archivos.crear", ruta="a", tipo="carpeta")) == "YA_EXISTE"


async def test_renombrar_y_borrar_carpeta(cliente, puente):
    await cliente.llamar("archivos.crear", ruta="d/sub/f.txt", tipo="archivo")
    await cliente.llamar("archivos.crear", ruta="otro", tipo="archivo")
    await cliente.llamar("archivos.renombrar", desde="d", hasta="e")
    assert (raiz(puente) / "e/sub/f.txt").exists()
    assert await codigo(cliente.llamar("archivos.renombrar", desde="e", hasta="otro")) == "YA_EXISTE"
    assert await codigo(cliente.llamar("archivos.renombrar", desde="e", hasta="e/sub/x")) == "RUTA_INVALIDA"
    await cliente.llamar("archivos.borrar", ruta="e")
    assert not (raiz(puente) / "e").exists()
    assert await codigo(cliente.llamar("archivos.borrar", ruta="e")) == "NO_EXISTE"


async def test_enlace_que_sale_de_la_raiz(cliente, puente, tmp_path):
    fuera = tmp_path / "afuera"
    fuera.mkdir()
    (fuera / "x").write_text("secreto")
    os.symlink(fuera, raiz(puente) / "fuera")
    r = await cliente.llamar("archivos.listar", ruta="")
    assert [(e["nombre"], e["tipo"]) for e in r["entradas"]] == [("fuera", "enlace")]
    assert await codigo(cliente.llamar("archivos.leer", ruta="fuera/x")) == "RUTA_INVALIDA"
    assert await codigo(cliente.llamar("archivos.listar", ruta="fuera")) == "RUTA_INVALIDA"
    await cliente.llamar("archivos.borrar", ruta="fuera")
    assert not os.path.lexists(raiz(puente) / "fuera")
    assert (fuera / "x").read_text() == "secreto"


async def test_borrar_raiz_prohibido(cliente):
    assert await codigo(cliente.llamar("archivos.borrar", ruta="")) == "RUTA_INVALIDA"


async def test_params_invalidos(cliente):
    assert await codigo(cliente.llamar("archivos.leer", ruta=3)) == "PARAMS_INVALIDOS"
    assert await codigo(cliente.llamar("archivos.crear", ruta="a", tipo="x")) == "PARAMS_INVALIDOS"
    assert await codigo(cliente.llamar("archivos.leer")) == "PARAMS_INVALIDOS"
