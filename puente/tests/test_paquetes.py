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
printf 'pyrefly\tinstalled\t1.5.0\t30000\n'
printf 'openjdk-21\tinstalled\t21.0.5\t200000\n'
printf 'linea rota sin tabuladores\n'
printf 'maven\tnot-installed\t\t\n'
echo "dpkg-query: no packages found matching otros" >&2
exit 1
"""

PKG_FALSO = """#!/bin/sh
echo "pkg $*"
"""

UV_FALSO = """#!/bin/sh
echo "uv $*"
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
        comando_uv=_guion(bin_ / "uv", UV_FALSO),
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
    assert set(por_id) == {"python", "javascript", "java", "cpp", "rust"}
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


def _pyright_falso(tmp_path, monkeypatch, con_node=True):
    """Un ``uv tool install pyright`` de mentira (y un ``node`` en el PATH si [con_node])."""
    dist = tmp_path / "uvtools" / "pyright" / "lib" / "python3.13" / "site-packages" / "pyright" / "dist"
    dist.mkdir(parents=True)
    (dist / "langserver.index.js").write_text("// pyright")
    (dist / "package.json").write_text('{"name": "pyright", "version": "1.1.414"}')
    monkeypatch.setenv("UV_TOOL_DIR", str(tmp_path / "uvtools"))
    bin_ = tmp_path / "binnode"
    bin_.mkdir(exist_ok=True)
    if con_node:
        _guion(bin_ / "node", "#!/bin/sh\n")
    monkeypatch.setenv("PATH", f"{bin_}:{tmp_path / 'bin'}:/usr/bin:/bin")
    return dist


async def test_catalogo_python_con_complementos(cliente, tmp_path, monkeypatch):
    _pyright_falso(tmp_path, monkeypatch)
    r = await cliente.llamar("paquetes.catalogo")
    py = next(l for l in r["lenguajes"] if l["id"] == "python")
    assert py["complementos"] == [
        {"id": "pyright", "instalado": True, "version": "1.1.414"},
        {"id": "ruff", "instalado": True, "version": "0.17.6"},
        {"id": "pyrefly", "instalado": True, "version": "1.5.0"},
    ]
    java = next(l for l in r["lenguajes"] if l["id"] == "java")
    assert java["complementos"] == []


async def test_pyright_sin_node_no_esta_instalado(cliente, tmp_path, monkeypatch):
    _pyright_falso(tmp_path, monkeypatch, con_node=False)
    r = await cliente.llamar("paquetes.catalogo")
    py = next(l for l in r["lenguajes"] if l["id"] == "python")
    assert py["complementos"][0] == {"id": "pyright", "instalado": False, "version": "1.1.414"}


async def test_pyright_ausente(cliente, tmp_path, monkeypatch):
    monkeypatch.setenv("UV_TOOL_DIR", str(tmp_path / "vacio"))
    r = await cliente.llamar("paquetes.catalogo")
    py = next(l for l in r["lenguajes"] if l["id"] == "python")
    assert py["complementos"][0] == {"id": "pyright", "instalado": False, "version": None}


async def test_instalar_y_quitar_pyright_con_uv(cliente):
    r = await cliente.llamar("paquetes.instalar", complemento="pyright")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "pkg install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold nodejs-lts" in salida
    assert "uv tool install --force pyright==1.1.414" in salida  # la versión probada, no la última
    assert "npm" not in salida and codigo == 0
    r = await cliente.llamar("paquetes.quitar", complemento="pyright")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "uv tool uninstall pyright" in salida and codigo == 0


async def test_instalar_ruff_con_pkg(cliente):
    r = await cliente.llamar("paquetes.instalar", complemento="ruff")
    salida, codigo = await salida_y_codigo(cliente, r["sesion_id"])
    assert "pkg install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold ruff" in salida
    assert codigo == 0


async def test_complemento_desconocido(cliente):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("paquetes.instalar", complemento="pylance")
    assert e.value.codigo == "COMPLEMENTO_DESCONOCIDO"
