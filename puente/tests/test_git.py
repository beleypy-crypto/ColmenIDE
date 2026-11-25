"""Pruebas de ``git.*`` con repositorios reales en carpetas temporales."""

import json
import os
import subprocess
from pathlib import Path

import pytest

from conftest import ErrorRemoto

IDENT = ["-c", "user.name=Prueba", "-c", "user.email=prueba@example.com"]


def git(cwd: Path, *args: str) -> str:
    """Git directo para preparar escenarios (con identidad propia)."""
    r = subprocess.run(
        ["git", *IDENT, *args], cwd=cwd, capture_output=True, text=True, check=True
    )
    return r.stdout


@pytest.fixture
def remoto(tmp_path) -> Path:
    ruta = tmp_path / "remoto.git"
    subprocess.run(["git", "init", "--bare", "-q", "-b", "main", str(ruta)], check=True)
    return ruta


def url(remoto: Path) -> str:
    return f"file://{remoto}"


async def fin(cliente, sid: str) -> int:
    p = await cliente.esperar_evento("sesion.terminada", lambda p: p["sesion_id"] == sid)
    return p["codigo_salida"]


async def identidad(cliente) -> None:
    await cliente.llamar(
        "git.configurar_identidad", nombre="Ana", correo="ana@example.com"
    )


async def confirmar(cliente, repo: str, archivo: str, texto: str, mensaje: str) -> None:
    ruta = Path(os.environ["RAIZ_PRUEBA"]) / repo / archivo
    ruta.write_text(texto)
    await cliente.llamar("git.preparar", repo=repo, rutas=[archivo])
    await cliente.llamar("git.commit", repo=repo, mensaje=mensaje)


@pytest.fixture(autouse=True)
def _raiz(puente, monkeypatch):
    monkeypatch.setenv("RAIZ_PRUEBA", str(puente.config.raiz))


async def test_askpass_creado_ejecutable_y_privado(puente):
    askpass = puente.config.dir_estado / "askpass.sh"
    assert askpass.stat().st_mode & 0o777 == 0o700


def test_askpass_imprime_usuario_y_token(tmp_path):
    from puente.git import crear_askpass

    askpass = crear_askpass(tmp_path)
    env = {**os.environ, "PUENTE_GIT_USUARIO": "ana", "PUENTE_GIT_TOKEN": "-n s\\ecreto"}

    def pedir(pregunta: str) -> str:
        return subprocess.run(
            [str(askpass), pregunta], env=env, capture_output=True, text=True, check=True
        ).stdout

    assert pedir("Username for 'https://x': ").strip() == "ana"
    assert pedir("Password for 'https://ana@x': ").strip() == "-n s\\ecreto"
    assert pedir("Password for 'https://ana@x': ").count("\n") == 1  # solo el valor


async def test_flujo_preparar_commit(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    (puente.config.raiz / "p" / "a.txt").write_text("hola\n")
    e = await cliente.llamar("git.estado", repo="p")
    assert e["rama"] == "main" and e["commit"] is None
    assert [(c["ruta"], c["sin_seguimiento"]) for c in e["cambios"]] == [("a.txt", True)]
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    e = await cliente.llamar("git.estado", repo="p")
    assert (e["cambios"][0]["indice"], e["cambios"][0]["arbol"]) == ("A", ".")
    r = await cliente.llamar("git.commit", repo="p", mensaje="primero")
    assert len(r["hash"]) == 40
    e = await cliente.llamar("git.estado", repo="p")
    assert e["cambios"] == [] and e["commit"] == r["hash"]


async def test_commit_sin_identidad(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    (puente.config.raiz / "p" / "a.txt").write_text("x")
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.commit", repo="p", mensaje="m")
    assert e.value.codigo == "SIN_IDENTIDAD"


async def test_commit_mensaje_vacio(cliente):
    await cliente.llamar("git.iniciar", repo="p")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.commit", repo="p", mensaje="  ")
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_commit_sin_cambios_es_git_error(cliente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.commit", repo="p", mensaje="nada")
    assert e.value.codigo == "GIT_ERROR"


async def test_quitar_en_repo_sin_commits(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    (puente.config.raiz / "p" / "a.txt").write_text("x")
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    await cliente.llamar("git.quitar", repo="p", rutas=["a.txt"])
    e = await cliente.llamar("git.estado", repo="p")
    assert [(c["ruta"], c["sin_seguimiento"]) for c in e["cambios"]] == [("a.txt", True)]


async def test_quitar_con_commits(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "uno\n", "c1")
    (puente.config.raiz / "p" / "a.txt").write_text("dos\n")
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    await cliente.llamar("git.quitar", repo="p", rutas=["a.txt"])
    (c,) = (await cliente.llamar("git.estado", repo="p"))["cambios"]
    assert (c["indice"], c["arbol"]) == (".", "M")


async def test_diff_modificado_preparado_y_sin_seguimiento(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "uno\n", "c1")
    (puente.config.raiz / "p" / "a.txt").write_text("dos\n")
    (puente.config.raiz / "p" / "nuevo.txt").write_text("recién\n")
    d = await cliente.llamar("git.diff", repo="p", ruta="a.txt")
    assert "-uno" in d["texto"] and "+dos" in d["texto"]
    assert (await cliente.llamar("git.diff", repo="p", ruta="a.txt", preparado=True))["texto"] == ""
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    d = await cliente.llamar("git.diff", repo="p", ruta="a.txt", preparado=True)
    assert "+dos" in d["texto"]
    d = await cliente.llamar("git.diff", repo="p", ruta="nuevo.txt")
    assert "+recién" in d["texto"]


async def test_ruta_con_tildes_en_estado(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    (puente.config.raiz / "p" / "ñandú.py").write_text("x")
    e = await cliente.llamar("git.estado", repo="p")
    assert e["cambios"][0]["ruta"] == "ñandú.py"


async def test_ramas_y_cambiar(cliente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "x", "c1")
    await cliente.llamar("git.cambiar_rama", repo="p", nombre="nueva", crear=True)
    r = await cliente.llamar("git.ramas", repo="p")
    assert {(b["nombre"], b["actual"]) for b in r["ramas"]} == {
        ("main", False),
        ("nueva", True),
    }
    await cliente.llamar("git.cambiar_rama", repo="p", nombre="main")
    r = await cliente.llamar("git.ramas", repo="p")
    assert [b["nombre"] for b in r["ramas"] if b["actual"]] == ["main"]


async def test_cambiar_rama_inexistente_y_nombre_con_guion(cliente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.cambiar_rama", repo="p", nombre="no-esta")
    assert e.value.codigo == "GIT_ERROR"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.cambiar_rama", repo="p", nombre="--detach")
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_no_es_repo(cliente, puente):
    (puente.config.raiz / "normal").mkdir()
    for metodo in ("git.estado", "git.ramas"):
        with pytest.raises(ErrorRemoto) as e:
            await cliente.llamar(metodo, repo="normal")
        assert e.value.codigo == "NO_ES_REPO"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.push", repo="normal")
    assert e.value.codigo == "NO_ES_REPO"


async def test_repo_fuera_de_la_raiz_y_no_existente(cliente):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.estado", repo="../fuera")
    assert e.value.codigo == "RUTA_INVALIDA"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.estado", repo="no-existe")
    assert e.value.codigo == "NO_EXISTE"
    await cliente.llamar("git.iniciar", repo="p")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.preparar", repo="p", rutas=["../x"])
    assert e.value.codigo == "RUTA_INVALIDA"


async def test_clonar_push_pull(cliente, puente, remoto):
    await identidad(cliente)
    r = await cliente.llamar("git.clonar", url=url(remoto), destino="a")
    assert await fin(cliente, r["sesion_id"]) == 0
    await confirmar(cliente, "a", "f.txt", "uno\n", "c1")
    assert await fin(cliente, (await cliente.llamar("git.push", repo="a"))["sesion_id"]) == 0
    r = await cliente.llamar("git.clonar", url=url(remoto), destino="b")
    assert await fin(cliente, r["sesion_id"]) == 0
    assert (puente.config.raiz / "b" / "f.txt").read_text() == "uno\n"
    await confirmar(cliente, "a", "g.txt", "dos\n", "c2")
    assert await fin(cliente, (await cliente.llamar("git.push", repo="a"))["sesion_id"]) == 0
    assert await fin(cliente, (await cliente.llamar("git.pull", repo="b"))["sesion_id"]) == 0
    assert (puente.config.raiz / "b" / "g.txt").read_text() == "dos\n"
    e = await cliente.llamar("git.estado", repo="b")
    assert e["upstream"] == "origin/main" and (e["adelante"], e["atras"]) == (0, 0)


async def test_pull_con_conflicto(cliente, puente, remoto):
    await identidad(cliente)
    for nombre in ("a", "b"):
        r = await cliente.llamar("git.clonar", url=url(remoto), destino=nombre)
        assert await fin(cliente, r["sesion_id"]) == 0
    await confirmar(cliente, "a", "f.txt", "base\n", "base")
    assert await fin(cliente, (await cliente.llamar("git.push", repo="a"))["sesion_id"]) == 0
    assert await fin(cliente, (await cliente.llamar("git.pull", repo="b"))["sesion_id"]) == 0
    await confirmar(cliente, "a", "f.txt", "de a\n", "cambio a")
    assert await fin(cliente, (await cliente.llamar("git.push", repo="a"))["sesion_id"]) == 0
    await confirmar(cliente, "b", "f.txt", "de b\n", "cambio b")
    assert await fin(cliente, (await cliente.llamar("git.pull", repo="b"))["sesion_id"]) != 0
    e = await cliente.llamar("git.estado", repo="b")
    assert [(c["ruta"], c["conflicto"]) for c in e["cambios"]] == [("f.txt", True)]


async def test_clonar_destino_existente_y_fuera(cliente, puente, remoto):
    (puente.config.raiz / "ya").mkdir()
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.clonar", url=url(remoto), destino="ya")
    assert e.value.codigo == "YA_EXISTE"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.clonar", url=url(remoto), destino="../fuera")
    assert e.value.codigo == "RUTA_INVALIDA"
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.clonar", url=url(remoto), destino="")
    assert e.value.codigo == "YA_EXISTE"


async def test_clonar_url_inexistente_termina_con_error_sin_bloquear(cliente, tmp_path):
    r = await cliente.llamar("git.clonar", url=f"file://{tmp_path}/nada.git", destino="x")
    assert await fin(cliente, r["sesion_id"]) != 0


async def test_credenciales_solo_por_entorno(cliente, puente, remoto):
    capturado = {}
    original = puente.sesiones.abrir

    def espia(*args, **kwargs):
        capturado.update(kwargs)
        return original(*args, **kwargs)

    puente.sesiones.abrir = espia
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "f.txt", "x", "c")
    git(puente.config.raiz / "p", "remote", "add", "origin", url(remoto))
    cred = {"usuario": "ana", "token": "tok-secreto-123"}
    r = await cliente.llamar("git.push", repo="p", credenciales=cred)
    assert await fin(cliente, r["sesion_id"]) == 0
    env = capturado["env_extra"]
    assert env["GIT_ASKPASS"] == str(puente.config.dir_estado / "askpass.sh")
    assert env["GIT_TERMINAL_PROMPT"] == "0"
    assert env["PUENTE_GIT_USUARIO"] == "ana" and env["PUENTE_GIT_TOKEN"] == "tok-secreto-123"
    assert "tok-secreto-123" not in capturado["comando"]
    assert "tok-secreto-123" not in json.dumps(await cliente.llamar("sesiones.listar"))


async def test_sin_credenciales_no_hay_askpass_y_no_pide_nada(cliente, puente, remoto):
    capturado = {}
    original = puente.sesiones.abrir
    puente.sesiones.abrir = lambda *a, **k: (capturado.update(k), original(*a, **k))[1]
    r = await cliente.llamar("git.clonar", url=url(remoto), destino="a")
    await fin(cliente, r["sesion_id"])
    assert "GIT_ASKPASS" not in capturado["env_extra"]
    assert capturado["env_extra"]["GIT_TERMINAL_PROMPT"] == "0"


async def test_credenciales_mal_formadas(cliente, puente, remoto):
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.clonar", url=url(remoto), destino="a", credenciales={"usuario": "x"})
    assert e.value.codigo == "PARAMS_INVALIDOS"


async def test_comando_lento_da_git_error_por_tiempo(cliente, puente, monkeypatch):
    from puente import git as modulo

    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    gancho = puente.config.raiz / "p" / ".git" / "hooks" / "pre-commit"
    gancho.write_text("#!/bin/sh\nsleep 30\n")
    gancho.chmod(0o755)
    (puente.config.raiz / "p" / "a.txt").write_text("x")
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    monkeypatch.setattr(modulo, "TIEMPO_COMMIT", 0.5)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.commit", repo="p", mensaje="lento")
    assert e.value.codigo == "GIT_ERROR"


async def test_diff_no_utf8_no_mata_la_conexion(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "uno\n", "c1")
    (puente.config.raiz / "p" / "a.txt").write_bytes(b"caf\xe9\n")
    d = await cliente.llamar("git.diff", repo="p", ruta="a.txt")
    assert "caf" in d["texto"]
    assert (await cliente.llamar("puente.info"))["protocolo"] == 1


async def test_quitar_sin_commits_archivo_preparado_y_editado(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    f = puente.config.raiz / "p" / "a.txt"
    f.write_text("uno\n")
    await cliente.llamar("git.preparar", repo="p", rutas=["a.txt"])
    f.write_text("editado\n")
    await cliente.llamar("git.quitar", repo="p", rutas=["a.txt"])
    e = await cliente.llamar("git.estado", repo="p")
    assert [(c["ruta"], c["sin_seguimiento"]) for c in e["cambios"]] == [("a.txt", True)]
    assert f.read_text() == "editado\n"


async def test_quitar_con_sonda_fallida_no_ejecuta_rm(cliente, puente, monkeypatch):
    from puente import git as modulo

    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "uno\n", "c1")
    original = modulo._ejecutar
    llamadas = []

    async def falsa(args, cwd=None, codigos_ok=(0,)):
        llamadas.append(args)
        if "--verify" in args:
            raise modulo.ErrorPuente("GIT_ERROR", "fallo raro")
        return await original(args, cwd=cwd, codigos_ok=codigos_ok)

    monkeypatch.setattr(modulo, "_ejecutar", falsa)
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.quitar", repo="p", rutas=["a.txt"])
    assert e.value.codigo == "GIT_ERROR"
    assert not any("rm" in a for a in llamadas)


async def test_ramas_con_etiqueta_homonima(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "x", "c1")
    git(puente.config.raiz / "p", "branch", "dup")
    git(puente.config.raiz / "p", "tag", "dup")
    r = await cliente.llamar("git.ramas", repo="p")
    assert "dup" in {b["nombre"] for b in r["ramas"]}
    await cliente.llamar("git.cambiar_rama", repo="p", nombre="dup")


async def test_ramas_en_repo_recien_iniciado(cliente):
    await cliente.llamar("git.iniciar", repo="p")
    r = await cliente.llamar("git.ramas", repo="p")
    assert r["ramas"] == [{"nombre": "main", "actual": True}]


# --- ronda final de correcciones ---------------------------------------


def _gancho(repo: Path, cuerpo: str) -> None:
    ruta = repo / ".git" / "hooks" / "pre-commit"
    ruta.write_text("#!/bin/sh\n" + cuerpo)
    ruta.chmod(0o755)


async def _repo_con_cambio(cliente, puente) -> Path:
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    repo = puente.config.raiz / "p"
    (repo / "f.txt").write_text("x")
    await cliente.llamar("git.preparar", repo="p", rutas=["f.txt"])
    return repo


async def test_commit_sobrevive_a_la_desconexion_del_cliente(cliente, puente):
    import asyncio

    repo = await _repo_con_cambio(cliente, puente)
    _gancho(repo, "sleep 1\n")
    llamada = asyncio.create_task(cliente.llamar("git.commit", repo="p", mensaje="lento"))
    await asyncio.sleep(0.3)
    await cliente.cerrar()
    with pytest.raises(ConnectionError):
        await llamada
    await asyncio.sleep(2)
    assert git(repo, "log", "--format=%s").strip() == "lento"
    assert not (repo / ".git" / "index.lock").exists()


async def test_comando_mutante_agotado_recibe_term_antes_de_kill(
    cliente, puente, tmp_path, monkeypatch
):
    import asyncio

    from puente import git as modulo

    monkeypatch.setattr(modulo, "TIEMPO_COMMIT", 0.5)
    repo = await _repo_con_cambio(cliente, puente)
    marca = tmp_path / "term.txt"
    _gancho(repo, f"trap 'echo term > \"{marca}\"; exit 1' TERM\nsleep 30 &\nwait\n")
    with pytest.raises(ErrorRemoto) as e:
        await cliente.llamar("git.commit", repo="p", mensaje="x")
    assert e.value.codigo == "GIT_ERROR"
    for _ in range(40):
        if marca.exists():
            break
        await asyncio.sleep(0.05)
    assert marca.exists()
    assert not (repo / ".git" / "index.lock").exists()


async def test_credenciales_desactivan_el_credential_helper(cliente, puente, remoto):
    capturado = {}
    original = puente.sesiones.abrir
    puente.sesiones.abrir = lambda *a, **k: (capturado.update(k), original(*a, **k))[1]
    (Path(os.environ["HOME"]) / ".gitconfig").write_text("[credential]\n\thelper = store\n")
    cred = {"usuario": "ana", "token": "tok-secreto-123"}
    r = await cliente.llamar("git.clonar", url=url(remoto), destino="a", credenciales=cred)
    await fin(cliente, r["sesion_id"])
    comando = capturado["comando"]
    assert comando.index("credential.helper=") < comando.index("clone")
    assert comando.startswith("git -c credential.helper= ")
    assert not (Path(os.environ["HOME"]) / ".git-credentials").exists()


async def test_sin_credenciales_no_toca_el_credential_helper(cliente, puente, remoto):
    capturado = {}
    original = puente.sesiones.abrir
    puente.sesiones.abrir = lambda *a, **k: (capturado.update(k), original(*a, **k))[1]
    r = await cliente.llamar("git.clonar", url=url(remoto), destino="a")
    await fin(cliente, r["sesion_id"])
    assert "credential.helper" not in capturado["comando"]


def test_askpass_usa_el_shell_de_prefix(tmp_path, monkeypatch):
    from puente.git import crear_askpass

    monkeypatch.setenv("PREFIX", "/data/usr")
    assert crear_askpass(tmp_path).read_text().startswith("#!/data/usr/bin/sh\n")
    monkeypatch.delenv("PREFIX")
    assert crear_askpass(tmp_path).read_text().startswith("#!/bin/sh\n")


async def test_comandos_de_lectura_no_toman_bloqueos_opcionales(cliente, puente, monkeypatch):
    import asyncio

    entornos = []
    original = asyncio.create_subprocess_exec

    async def espia(*args, **kwargs):
        entornos.append((args, kwargs["env"]))
        return await original(*args, **kwargs)

    monkeypatch.setattr(asyncio, "create_subprocess_exec", espia)
    await cliente.llamar("git.iniciar", repo="p")
    await cliente.llamar("git.estado", repo="p")
    estado = [e for a, e in entornos if "status" in a]
    iniciar = [e for a, e in entornos if "init" in a]
    assert estado and estado[0]["GIT_OPTIONAL_LOCKS"] == "0"
    assert iniciar and "GIT_OPTIONAL_LOCKS" not in iniciar[0]


async def test_estado_informa_fusion_en_curso_y_origen(cliente, puente):
    await cliente.llamar("git.iniciar", repo="p")
    await identidad(cliente)
    await confirmar(cliente, "p", "a.txt", "base\n", "base")
    repo = puente.config.raiz / "p"
    e = await cliente.llamar("git.estado", repo="p")
    assert e["fusion_en_curso"] is False and e["origen"] is None

    def git(*args: str) -> subprocess.CompletedProcess:
        return subprocess.run(
            ["git", "-C", str(repo), "-c", "user.name=x", "-c", "user.email=x@x", *args],
            capture_output=True, text=True,
        )

    git("remote", "add", "origin", "https://example.com/yo/repo.git")
    git("switch", "-q", "-c", "otra")
    (repo / "a.txt").write_text("de otra\n")
    git("commit", "-qam", "otra")
    git("switch", "-q", "main")
    (repo / "a.txt").write_text("de main\n")
    git("commit", "-qam", "main")
    assert git("merge", "otra").returncode != 0  # conflicto
    e = await cliente.llamar("git.estado", repo="p")
    assert e["fusion_en_curso"] is True
    assert e["origen"] == "https://example.com/yo/repo.git"
