"""Pruebas de archivos.vigilar / archivos.dejar_de_vigilar."""

import asyncio
import subprocess

import pytest

from puente.vigilante import escanear

from conftest import ErrorRemoto

INTERVALO = 0.2


def _con(rutas):
    return lambda p: any(r in p["rutas"] for r in rutas)


async def _vigilar(cliente, ruta="p"):
    return (await cliente.llamar("archivos.vigilar", ruta=ruta, intervalo=INTERVALO))[
        "vigilancia_id"
    ]


async def test_avisa_archivo_creado(cliente, puente):
    (puente.config.raiz / "p").mkdir()
    vid = await _vigilar(cliente)
    (puente.config.raiz / "p" / "nuevo.py").write_text("x")
    ev = await cliente.esperar_evento("archivos.cambio", _con(["p/nuevo.py"]))
    assert ev["vigilancia_id"] == vid
    assert ev["rutas"] == sorted(ev["rutas"])
    assert ev["truncado"] is False


async def test_primera_pasada_no_emite(cliente, puente):
    (puente.config.raiz / "p").mkdir()
    (puente.config.raiz / "p" / "a.py").write_text("x")
    await _vigilar(cliente)
    with pytest.raises(TimeoutError):
        await cliente.esperar_evento("archivos.cambio", tiempo=INTERVALO * 4)


async def test_avisa_modificado_y_borrado(cliente, puente):
    p = puente.config.raiz / "p"
    p.mkdir()
    (p / "a.py").write_text("uno")
    await _vigilar(cliente)
    (p / "a.py").write_text("dos y más")
    await cliente.esperar_evento("archivos.cambio", _con(["p/a.py"]))
    (p / "a.py").unlink()
    await cliente.esperar_evento("archivos.cambio", _con(["p/a.py"]))


async def test_ignora_node_modules(cliente, puente):
    p = puente.config.raiz / "p"
    (p / "node_modules").mkdir(parents=True)
    await _vigilar(cliente)
    (p / "node_modules" / "x.js").write_text("x")
    (p / "visible.txt").write_text("x")
    ev = await cliente.esperar_evento("archivos.cambio", _con(["p/visible.txt"]))
    assert not any("node_modules" in r for r in ev["rutas"])
    with pytest.raises(TimeoutError):
        await cliente.esperar_evento(
            "archivos.cambio",
            lambda p: any("node_modules" in r for r in p["rutas"]),
            tiempo=INTERVALO * 5,
        )


async def test_avisa_cambio_de_git_head(cliente, puente):
    p = puente.config.raiz / "p"
    p.mkdir()
    git = ["git", "-c", "user.name=t", "-c", "user.email=t@t"]
    subprocess.run([*git, "init", "-q"], cwd=p, check=True)
    (p / "a.txt").write_text("x")
    await _vigilar(cliente)
    subprocess.run([*git, "add", "a.txt"], cwd=p, check=True)
    subprocess.run([*git, "commit", "-q", "-m", "m"], cwd=p, check=True)
    ev = await cliente.esperar_evento(
        "archivos.cambio", _con(["p/.git/HEAD", "p/.git/index"])
    )
    assert not any(r.startswith("p/.git/objects") for r in ev["rutas"])


async def test_dejar_de_vigilar(cliente, puente):
    p = puente.config.raiz / "p"
    p.mkdir()
    vid = await _vigilar(cliente)
    assert await cliente.llamar("archivos.dejar_de_vigilar", vigilancia_id=vid) == {}
    (p / "n.txt").write_text("x")
    with pytest.raises(TimeoutError):
        await cliente.esperar_evento("archivos.cambio", tiempo=INTERVALO * 5)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.dejar_de_vigilar", vigilancia_id=vid)
    assert e.value.codigo == "NO_EXISTE"


async def test_errores_de_ruta(cliente, puente):
    (puente.config.raiz / "f.txt").write_text("x")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.vigilar", ruta="nada")
    assert e.value.codigo == "NO_EXISTE"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.vigilar", ruta="f.txt")
    assert e.value.codigo == "NO_ES_CARPETA"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("archivos.vigilar", ruta="", intervalo=0)
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_ids_unicos_y_fin_al_cerrar(cliente, puente):
    (puente.config.raiz / "p").mkdir()
    a = await _vigilar(cliente)
    b = await _vigilar(cliente)
    assert a != b
    await cliente.reconectar()
    await asyncio.sleep(INTERVALO * 2)
    tareas = [
        t for t in asyncio.all_tasks() if "_vigilar" in getattr(t.get_coro(), "__qualname__", "")
    ]
    assert tareas == []


async def test_no_sigue_enlaces_a_carpetas(tmp_path):
    base = tmp_path / "r"
    (base / "d").mkdir(parents=True)
    (base / "d" / "lazo").symlink_to(base / "d")
    (tmp_path / "fuera").mkdir()
    (tmp_path / "fuera" / "x").write_text("x")
    (base / "ext").symlink_to(tmp_path / "fuera")
    snap, trunc = escanear(base, base)
    assert set(snap) == {"d", "d/lazo", "ext"}
    assert not trunc


async def test_trunca_al_superar_el_limite(tmp_path):
    for i in range(10):
        (tmp_path / f"f{i}").write_text("x")
    snap, trunc = escanear(tmp_path, tmp_path, limite=4)
    assert len(snap) == 4 and trunc


async def test_conserva_cambios_si_la_cola_esta_llena(crear_puente, crear_cliente):
    puente = await crear_puente()
    cliente = await crear_cliente(puente)
    (puente.config.raiz / "p").mkdir()
    con = next(iter(puente._conexiones))
    original = con.emitir
    rechazos = 2

    async def emitir(evento, params):
        nonlocal rechazos
        if rechazos:
            rechazos -= 1
            return False
        return await original(evento, params)

    con.emitir = emitir
    await _vigilar(cliente)
    (puente.config.raiz / "p" / "a.txt").write_text("x")
    await asyncio.sleep(INTERVALO * 1.5)
    (puente.config.raiz / "p" / "b.txt").write_text("x")
    ev = await cliente.esperar_evento("archivos.cambio", _con(["p/b.txt"]))
    assert "p/a.txt" in ev["rutas"]


def test_escanear_ignora_los_temporales_del_puente(tmp_path):
    carpeta = tmp_path / "p"
    carpeta.mkdir()
    (carpeta / "a.py").write_text("x")
    (carpeta / ".puente-84b8706e9e8d7fce.tmp").write_text("x")
    snap, _ = escanear(carpeta, carpeta)
    assert list(snap) == ["a.py"]
