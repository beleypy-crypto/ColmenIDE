"""Pruebas de ``paquetes.*`` con ``dpkg-query`` y ``pkg`` falsos."""

import base64
import stat

import pytest

from conftest import ErrorRemoto

DPKG_FALSO = r"""#!/bin/sh
printf 'python\tinstalled\t3.13.1\t120000\n'
printf 'uv\tinstalled\t0.13.9\t30000\n'
printf 'ruff\tinstalled\t0.17.6\t20000\n'
printf 'nodejs-lts\tinstalled\t24.22.3\t60000\n'
printf 'openjdk-21\tinstalled\t21.0.5\t200000\n'
printf 'linea rota sin tabuladores\n'
printf 'maven\tnot-installed\t\t\n'
echo "dpkg-query: no packages found matching otros" >&2
exit 1
"""

PKG_FALSO = """#!/bin/sh
echo "pkg $*"
"""

NPM_FALSO = """#!/bin/sh
echo "npm $*"
"""


def _guion(ruta, texto):
    ruta.write_text(texto)
    ruta.chmod(ruta.stat().st_mode | stat.S_IXUSR)
    return str(ruta)


@pytest.fixture
async def cliente(tmp_path, crear_puente, crear_cliente):
    bin_ = tmp_path / "bin"
    bin_.mkdir()
    servidor = await crear_puente(
        comando_dpkg_query=_guion(bin_ / "dpkg-query", DPKG_FALSO),
        comando_pkg=_guion(bin_ / "pkg", PKG_FALSO),
        comando_npm=_guion(bin_ / "npm", NPM_FALSO),
        dir_node_modules=tmp_path / "node_modules",
    )
    return await crear_cliente(servidor)


async def salida_y_codigo(cliente, sid: str) -> tuple[str, int]:
    fin = await cliente.esperar_evento("sesion.terminada", lambda p: p["sesion_id"] == sid)
    texto = ""
    while True:  # los eventos de salida anteriores al fin siguen en el búfer
        try:
            p = await cliente.esperar_evento(
                "sesion.salida", lambda p: p["sesion_id"] == sid, tiempo=0.2
            )
        except TimeoutError:
            break
        texto += base64.b64decode(p["datos_b64"]).decode("utf-8", "replace")
    return texto, fin["codigo_salida"]


async def test_catalogo_estado(cliente):
    r = await cliente.llamar("paquetes.catalogo")
    por_id = {l["id"]: l for l in r["lenguajes"]}
    assert set(por_id) == {"python", "javascript", "java", "cpp", "rust", "ayuda-python"}
    py = por_id["python"]
    assert py["paquetes"] == ["python", "uv"]
    assert py["instalado"] is True and py["version"] == "3.13.1" and py["tamano_kib"] == 150000
    js = por_id["javascript"]
    assert js["paquetes"] == ["nodejs-lts", "npm"]
    assert js["instalado"] is False  # falta npm (ya no viene con nodejs-lts)
    java = por_id["java"]
    assert java["paquetes"] == ["openjdk-21", "maven", "gradle"]
    assert java["instalado"] is False  # faltan maven y gradle
    assert java["tamano_kib"] == 200000
    assert java["version"] == "21.0.5"
    rust = por_id["rust"]
    assert rust["instalado"] is False and rust["version"] is None and rust["tamano_kib"] == 0


async def test_instalar_java(cliente):
    r = await cliente.llamar("paquetes.instalar", lenguaje="java")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "pkg install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold openjdk-21 maven gradle" in salida
    assert codigo == 0


async def test_quitar(cliente):
    r = await cliente.llamar("paquetes.quitar", lenguaje="rust")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "pkg uninstall -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold rust" in salida and codigo == 0


async def test_quitar_python_prohibido(cliente):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("paquetes.quitar", lenguaje="python")
    assert e.value.codigo == "REQUERIDO_POR_PUENTE"


async def test_lenguaje_desconocido(cliente):
    for metodo in ("paquetes.instalar", "paquetes.quitar"):
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar(metodo, lenguaje="cobol")
        assert e.value.codigo == "LENGUAJE_DESCONOCIDO"


async def test_dpkg_query_inexistente_da_interno(tmp_path, crear_puente, crear_cliente):
    servidor = await crear_puente(comando_dpkg_query=str(tmp_path / "no-existe"))
    cliente = await crear_cliente(servidor)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("paquetes.catalogo")
    assert e.value.codigo == "INTERNO"


async def test_dpkg_query_colgado_da_interno(tmp_path, monkeypatch, crear_puente, crear_cliente):
    from puente import paquetes

    monkeypatch.setattr(paquetes, "TIEMPO_DPKG", 0.3)
    colgado = _guion(tmp_path / "dpkg-lento", "#!/bin/sh\nsleep 30\n")
    servidor = await crear_puente(comando_dpkg_query=colgado)
    cliente = await crear_cliente(servidor)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("paquetes.catalogo")
    assert e.value.codigo == "INTERNO"


async def test_param_lenguaje_ausente(cliente):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("paquetes.instalar")
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_pkg_evita_preguntas_de_dpkg(tmp_path, crear_puente, crear_cliente):
    servidor = await crear_puente(
        comando_dpkg_query="dpkg-query", comando_pkg="pkg"
    )
    capturado = {}
    original = servidor.sesiones.abrir
    servidor.sesiones.abrir = lambda *a, **k: (capturado.update(k), original(*a, **k))[1]
    cliente = await crear_cliente(servidor)
    await cliente.llamar("paquetes.instalar", lenguaje="rust")
    assert (
        "pkg install -y -o Dpkg::Options::=--force-confdef "
        "-o Dpkg::Options::=--force-confold rust"
    ) in capturado["comando"]


async def test_catalogo_ayuda_python(cliente, tmp_path):
    def ayuda(r):
        return next(l for l in r["lenguajes"] if l["id"] == "ayuda-python")

    sin = ayuda(await cliente.llamar("paquetes.catalogo"))
    assert sin["paquetes"] == ["ruff", "nodejs-lts", "npm", "pyright"]
    assert sin["instalado"] is False  # faltan npm y pyright
    pyright = tmp_path / "node_modules" / "pyright"
    pyright.mkdir(parents=True)
    (pyright / "package.json").write_text('{"name": "pyright", "version": "1.1.407"}')
    (pyright / "dist.js").write_bytes(b"x" * 4096)
    dpkg = tmp_path / "bin" / "dpkg-query"
    dpkg.write_text(DPKG_FALSO.replace("exit 1", "printf 'npm\\tinstalled\\t12.2.3\\t10000\\n'\nexit 1"))
    con = ayuda(await cliente.llamar("paquetes.catalogo"))
    assert con["instalado"] is True
    assert con["version"] == "Pyright 1.1.407 · Ruff 0.17.6"
    assert con["tamano_kib"] >= 20000 + 60000 + 10000 + 4


async def test_instalar_ayuda_python_usa_npm(cliente):
    r = await cliente.llamar("paquetes.instalar", lenguaje="ayuda-python")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "pkg install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold ruff nodejs-lts npm" in salida
    assert "npm install -g pyright" in salida
    assert codigo == 0


async def test_quitar_ayuda_python_no_quita_node(cliente):
    r = await cliente.llamar("paquetes.quitar", lenguaje="ayuda-python")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "npm uninstall -g pyright" in salida
    assert "pkg uninstall -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold ruff" in salida
    assert "nodejs-lts" not in salida.split("npm uninstall")[1]
    assert codigo == 0
