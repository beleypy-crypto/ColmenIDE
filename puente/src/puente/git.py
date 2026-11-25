"""Métodos ``git.*``: estado, índice, commits, ramas y operaciones remotas."""

import asyncio
import os
import shlex
import signal
from pathlib import Path
from typing import TYPE_CHECKING

from puente.protocolo import ErrorPuente
from puente.rutas import resolver

if TYPE_CHECKING:
    from puente.servidor import Conexion, Servidor

TIEMPO_COMANDO = 60.0
TIEMPO_COMMIT = 600.0  # los hooks de pre-commit pueden tardar mucho
GRACIA_TERM = 5.0  # tiempo entre SIGTERM y SIGKILL en comandos que modifican

_ASKPASS = """case "$1" in
  Username*) printf '%s\\n' "$PUENTE_GIT_USUARIO" ;;
  *) printf '%s\\n' "$PUENTE_GIT_TOKEN" ;;
esac
"""

_MARCAS_SIN_IDENTIDAD = (
    "please tell me who you are",
    "no email was given",
    "no name was given",
    "user.useconfigonly",
    "empty ident name",
    "unable to auto-detect",
)


def crear_askpass(dir_estado: Path) -> Path:
    """Crea (de forma atómica) ``askpass.sh`` con permisos 0o700 y devuelve su ruta."""
    destino = dir_estado / "askpass.sh"
    temporal = dir_estado / f".askpass-{os.getpid()}.tmp"
    prefijo = os.environ.get("PREFIX")  # Android no tiene /bin/sh
    shell = f"{prefijo}/bin/sh" if prefijo else "/bin/sh"
    fd = os.open(temporal, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o700)
    with os.fdopen(fd, "w") as f:
        f.write(f"#!{shell}\n{_ASKPASS}")
    os.chmod(temporal, 0o700)
    os.replace(temporal, destino)
    return destino


def _decodificar(datos: bytes) -> str:
    return datos.decode("utf-8", "surrogateescape")


def parsear_estado(salida: bytes) -> dict:
    """Analiza ``git status --porcelain=v2 --branch -z``."""
    estado: dict = {
        "rama": None,
        "commit": None,
        "upstream": None,
        "adelante": 0,
        "atras": 0,
        "cambios": [],
    }
    campos = [_decodificar(c) for c in salida.split(b"\0")]
    i = 0
    while i < len(campos):
        campo = campos[i]
        i += 1
        if not campo:
            continue
        if campo.startswith("# "):
            _cabecera(estado, campo[2:])
        elif campo[0] == "1":
            p = campo.split(" ", 8)
            estado["cambios"].append(_cambio(p[8], None, p[1]))
        elif campo[0] == "2":
            p = campo.split(" ", 9)
            original = campos[i] if i < len(campos) else None
            i += 1
            estado["cambios"].append(_cambio(p[9], original, p[1]))
        elif campo[0] == "u":
            p = campo.split(" ", 10)
            estado["cambios"].append(_cambio(p[10], None, p[1], conflicto=True))
        elif campo[0] == "?":
            estado["cambios"].append(
                _cambio(campo[2:], None, "..", sin_seguimiento=True)
            )
        # «!» (ignorados) y cualquier otra cosa se omiten
    return estado


def _cabecera(estado: dict, texto: str) -> None:
    clave, _, valor = texto.partition(" ")
    if clave == "branch.oid":
        estado["commit"] = None if valor == "(initial)" else valor
    elif clave == "branch.head":
        estado["rama"] = None if valor == "(detached)" else valor
    elif clave == "branch.upstream":
        estado["upstream"] = valor
    elif clave == "branch.ab":
        adelante, atras = valor.split()
        estado["adelante"], estado["atras"] = int(adelante[1:]), int(atras[1:])


def _cambio(
    ruta: str,
    original: str | None,
    xy: str,
    conflicto: bool = False,
    sin_seguimiento: bool = False,
) -> dict:
    return {
        "ruta": ruta,
        "original": original,
        "indice": xy[0],
        "arbol": xy[1],
        "conflicto": conflicto,
        "sin_seguimiento": sin_seguimiento,
    }


def _entorno(solo_lectura: bool = False) -> dict[str, str]:
    env = {
        **os.environ,
        "GIT_TERMINAL_PROMPT": "0",
        "GIT_LITERAL_PATHSPECS": "1",
        "GIT_EDITOR": "true",
        "LC_ALL": "C",
    }
    if solo_lectura:
        # Que git status no reescriba .git/index ni choque con el git de la terminal.
        env["GIT_OPTIONAL_LOCKS"] = "0"
    return env


# Procesos git que modifican el repositorio y siguen vivos (para pararlos al cerrar).
_PROCESOS_MUTANTES: set[asyncio.subprocess.Process] = set()
_TAREAS_MUTANTES: set[asyncio.Task] = set()


def _senalar(proc: asyncio.subprocess.Process, senal: int) -> None:
    try:
        os.killpg(proc.pid, senal)
    except ProcessLookupError:
        pass


async def _comunicar_mutante(
    proc: asyncio.subprocess.Process, tiempo: float
) -> tuple[bytes, bytes, bool]:
    """Espera al proceso; al agotar el tiempo, SIGTERM (git borra sus candados) y SIGKILL tras la gracia."""
    agotado = False
    try:
        try:
            salida, error = await asyncio.wait_for(proc.communicate(), tiempo)
        except TimeoutError:
            agotado = True
            salida = error = b""
            _senalar(proc, signal.SIGTERM)
            try:
                await asyncio.wait_for(proc.wait(), GRACIA_TERM)
            except TimeoutError:
                _senalar(proc, signal.SIGKILL)
                await proc.wait()
    finally:
        _PROCESOS_MUTANTES.discard(proc)
    return salida, error, agotado


async def terminar_mutantes() -> None:
    """Al cerrar el servidor: SIGTERM a los comandos que modifican y SIGKILL tras la gracia."""
    procesos = [p for p in _PROCESOS_MUTANTES if p.returncode is None]
    for p in procesos:
        _senalar(p, signal.SIGTERM)
    if procesos:
        try:
            await asyncio.wait_for(
                asyncio.gather(*(p.wait() for p in procesos)), GRACIA_TERM
            )
        except TimeoutError:
            for p in procesos:
                _senalar(p, signal.SIGKILL)
    if _TAREAS_MUTANTES:
        await asyncio.wait(list(_TAREAS_MUTANTES), timeout=GRACIA_TERM)


async def _ejecutar(
    args: list[str],
    cwd: Path | None = None,
    codigos_ok: tuple[int, ...] = (0,),
    mutante: bool = False,
    largo: bool = False,
) -> tuple[bytes, str]:
    """Ejecuta git sin bloquear el bucle; devuelve (stdout, stderr) o lanza el error del protocolo.

    Los comandos ``mutante`` no se matan al cancelarse el manejador (dejarían
    candados y árboles a medias): corren hasta terminar.
    """
    try:
        proc = await asyncio.create_subprocess_exec(
            "git",
            *args,
            cwd=cwd,
            env=_entorno(solo_lectura=not mutante),
            stdin=asyncio.subprocess.DEVNULL,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
            start_new_session=True,
        )
    except OSError as e:
        raise ErrorPuente("GIT_ERROR", f"No se pudo ejecutar git: {e.strerror or e}.") from e
    tiempo = TIEMPO_COMMIT if largo else TIEMPO_COMANDO
    if mutante:
        _PROCESOS_MUTANTES.add(proc)
        tarea = asyncio.ensure_future(_comunicar_mutante(proc, tiempo))
        _TAREAS_MUTANTES.add(tarea)
        tarea.add_done_callback(_TAREAS_MUTANTES.discard)
        salida, error, agotado = await asyncio.shield(tarea)
        if agotado:
            raise ErrorPuente("GIT_ERROR", "git tardó demasiado y se canceló.")
    else:
        try:
            salida, error = await asyncio.wait_for(proc.communicate(), tiempo)
        except (TimeoutError, asyncio.CancelledError) as e:
            _senalar(proc, signal.SIGKILL)
            await proc.wait()
            if isinstance(e, asyncio.CancelledError):
                raise
            raise ErrorPuente("GIT_ERROR", "git tardó demasiado y se canceló.") from None
    texto_error = _decodificar(error).strip()
    if proc.returncode not in codigos_ok:
        if "not a git repository" in texto_error:
            raise ErrorPuente("NO_ES_REPO", "La carpeta no es un repositorio Git.")
        if any(m in texto_error.lower() for m in _MARCAS_SIN_IDENTIDAD):
            raise ErrorPuente("SIN_IDENTIDAD", "Falta configurar tu nombre y correo de Git.")
        mensaje = texto_error or _decodificar(salida).strip() or f"git terminó con código {proc.returncode}."
        raise ErrorPuente("GIT_ERROR", mensaje)
    return salida, texto_error


def _texto(params: dict, nombre: str) -> str:
    valor = params[nombre]
    if not isinstance(valor, str):
        raise ErrorPuente("PARAMS_INVALIDOS", f"«{nombre}» debe ser un texto.")
    return valor


def _rutas(params: dict) -> list[str]:
    rutas = params["rutas"]
    if not isinstance(rutas, list) or not all(isinstance(r, str) for r in rutas):
        raise ErrorPuente("PARAMS_INVALIDOS", "«rutas» debe ser una lista de textos.")
    return rutas


def _credenciales(params: dict, dir_estado: Path) -> dict[str, str]:
    """Entorno de git: nunca bloquea pidiendo datos; con credenciales usa GIT_ASKPASS."""
    env = {"GIT_TERMINAL_PROMPT": "0", "GIT_MERGE_AUTOEDIT": "no"}
    cred = params.get("credenciales")
    if cred is None:
        return env
    if (
        not isinstance(cred, dict)
        or not isinstance(cred.get("usuario"), str)
        or not isinstance(cred.get("token"), str)
    ):
        raise ErrorPuente(
            "PARAMS_INVALIDOS", "«credenciales» debe tener «usuario» y «token» de texto."
        )
    env.update(
        GIT_ASKPASS=str(dir_estado / "askpass.sh"),
        PUENTE_GIT_USUARIO=cred["usuario"],
        PUENTE_GIT_TOKEN=cred["token"],
    )
    return env


class ModuloGit:
    def __init__(self, servidor: "Servidor"):
        self._servidor = servidor

    def registrar(self) -> None:
        r = self._servidor.enrutador.registrar
        r("git.estado", self._estado)
        r("git.diff", self._diff)
        r("git.preparar", self._preparar)
        r("git.quitar", self._quitar)
        r("git.commit", self._commit)
        r("git.configurar_identidad", self._configurar_identidad)
        r("git.ramas", self._ramas)
        r("git.cambiar_rama", self._cambiar_rama)
        r("git.iniciar", self._iniciar)
        r("git.clonar", self._clonar)
        r("git.push", self._push)
        r("git.pull", self._pull)

    # --- utilidades -----------------------------------------------------

    def _carpeta(self, params: dict) -> Path:
        repo = _texto(params, "repo")
        ruta = resolver(self._servidor.config.raiz, repo)
        if not ruta.exists():
            raise ErrorPuente("NO_EXISTE", f"No existe: {repo or '/'}.")
        if not ruta.is_dir():
            raise ErrorPuente("NO_ES_CARPETA", f"No es una carpeta: {repo}.")
        return ruta

    @staticmethod
    def _confinadas(repo: Path, rutas: list[str]) -> list[str]:
        for r in rutas:
            resolver(repo, r, seguir_enlace_final=False)
        return rutas

    async def _repo(self, params: dict) -> Path:
        ruta = self._carpeta(params)
        await _ejecutar(["rev-parse", "--git-dir"], cwd=ruta)
        return ruta

    # --- métodos cortos -------------------------------------------------

    async def _estado(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        salida, _ = await _ejecutar(
            ["-C", str(repo), "status", "--porcelain=v2", "--branch", "-z"]
        )
        estado = parsear_estado(salida)
        # Una fusión con conflictos resueltos igual que HEAD no deja cambios, pero hay que hacer commit.
        fusion, _ = await _ejecutar(
            ["-C", str(repo), "rev-parse", "-q", "--verify", "MERGE_HEAD"], codigos_ok=(0, 1)
        )
        estado["fusion_en_curso"] = bool(fusion.strip())
        origen, _ = await _ejecutar(
            ["-C", str(repo), "config", "--get", "remote.origin.url"], codigos_ok=(0, 1)
        )
        estado["origen"] = _decodificar(origen).strip() or None
        return estado

    async def _diff(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        ruta = self._confinadas(repo, [_texto(params, "ruta")])[0]
        preparado = bool(params.get("preparado", False))
        base = ["-C", str(repo)]
        if not preparado:
            sin_seg, _ = await _ejecutar(
                [*base, "ls-files", "--others", "--exclude-standard", "-z", "--", ruta]
            )
            if sin_seg:
                salida, _ = await _ejecutar(
                    [*base, "diff", "--no-color", "--no-index", "--", "/dev/null", ruta],
                    codigos_ok=(0, 1),
                )
                return {"texto": salida.decode("utf-8", "replace")}
        extra = ["--cached"] if preparado else []
        salida, _ = await _ejecutar([*base, "diff", "--no-color", *extra, "--", ruta])
        return {"texto": salida.decode("utf-8", "replace")}

    async def _preparar(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        rutas = self._confinadas(repo, _rutas(params))
        if rutas:
            await _ejecutar(["-C", str(repo), "add", "--", *rutas], mutante=True)
        return {}

    async def _quitar(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        rutas = self._confinadas(repo, _rutas(params))
        if not rutas:
            return {}
        base = ["-C", str(repo)]
        await _ejecutar([*base, "rev-parse", "--git-dir"])
        # Con -q, el código 1 (sin salida) significa solo «HEAD no resuelve».
        cabeza, _ = await _ejecutar(
            [*base, "rev-parse", "--verify", "-q", "HEAD"], codigos_ok=(0, 1)
        )
        if cabeza.strip():
            await _ejecutar([*base, "restore", "--staged", "--", *rutas], mutante=True)
        else:
            await _ejecutar(
                [*base, "rm", "--cached", "-f", "-r", "-q", "--", *rutas], mutante=True
            )
        return {}

    async def _commit(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        mensaje = _texto(params, "mensaje")
        if not mensaje.strip():
            raise ErrorPuente("PARAMS_INVALIDOS", "El mensaje del commit no puede estar vacío.")
        base = ["-C", str(repo)]
        await _ejecutar(
            [*base, "-c", "user.useConfigOnly=true", "commit", "-m", mensaje],
            mutante=True,
            largo=True,
        )
        salida, _ = await _ejecutar([*base, "rev-parse", "HEAD"])
        return {"hash": _decodificar(salida).strip()}

    async def _configurar_identidad(self, params: dict, conexion: "Conexion") -> dict:
        nombre = _texto(params, "nombre").strip()
        correo = _texto(params, "correo").strip()
        if not nombre or not correo:
            raise ErrorPuente("PARAMS_INVALIDOS", "Indica nombre y correo.")
        await _ejecutar(["config", "--global", "--", "user.name", nombre], mutante=True)
        await _ejecutar(["config", "--global", "--", "user.email", correo], mutante=True)
        return {}

    async def _ramas(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        salida, _ = await _ejecutar(
            [
                "-C",
                str(repo),
                "for-each-ref",
                "--format=%(HEAD)%(refname:lstrip=2)",
                "refs/heads",
            ]
        )
        ramas = [
            {"nombre": linea[1:], "actual": linea[0] == "*"}
            for linea in _decodificar(salida).splitlines()
            if linea
        ]
        if not any(r["actual"] for r in ramas):
            # Rama aún sin commits (o HEAD separado: entonces no hay salida).
            actual, _ = await _ejecutar(
                ["-C", str(repo), "symbolic-ref", "-q", "--short", "HEAD"],
                codigos_ok=(0, 1),
            )
            nombre = _decodificar(actual).strip()
            if nombre:
                ramas.insert(0, {"nombre": nombre, "actual": True})
        return {"ramas": ramas}

    async def _cambiar_rama(self, params: dict, conexion: "Conexion") -> dict:
        repo = self._carpeta(params)
        nombre = _texto(params, "nombre")
        if not nombre or nombre.startswith("-"):
            raise ErrorPuente("PARAMS_INVALIDOS", "Nombre de rama no válido.")
        crear = ["-c"] if params.get("crear", False) else []
        await _ejecutar(["-C", str(repo), "switch", *crear, nombre], mutante=True)
        return {}

    async def _iniciar(self, params: dict, conexion: "Conexion") -> dict:
        repo = _texto(params, "repo")
        ruta = resolver(self._servidor.config.raiz, repo)
        if ruta.exists() and not ruta.is_dir():
            raise ErrorPuente("NO_ES_CARPETA", f"No es una carpeta: {repo}.")
        ruta.mkdir(parents=True, exist_ok=True)
        await _ejecutar(["-C", str(ruta), "init", "-q", "-b", "main"], mutante=True)
        return {}

    # --- operaciones largas (sesiones de proceso) -----------------------

    def _lanzar(
        self, argv: list[str], cwd: Path, params: dict, conexion: "Conexion"
    ) -> dict:
        env = _credenciales(params, self._servidor.config.dir_estado)
        if params.get("credenciales") is not None:
            # Un credential.helper (p. ej. store) escribiría el token en disco.
            argv = ["-c", "credential.helper=", *argv]
        sid = self._servidor.sesiones.abrir(
            tipo="proceso",
            comando=shlex.join(["git", *argv]),
            cwd=cwd,
            env_extra=env,
            conexion=conexion,
        )
        return {"sesion_id": sid}

    async def _clonar(self, params: dict, conexion: "Conexion") -> dict:
        raiz = self._servidor.config.raiz
        url = _texto(params, "url")
        destino = _texto(params, "destino")
        if not url.strip():
            raise ErrorPuente("PARAMS_INVALIDOS", "Falta la URL del repositorio.")
        absoluto = resolver(raiz, destino, seguir_enlace_final=False)
        if os.path.lexists(absoluto):
            raise ErrorPuente("YA_EXISTE", f"Ya existe: {destino or '/'}.")
        relativo = os.path.relpath(absoluto, os.path.realpath(raiz))
        return self._lanzar(
            ["clone", "--progress", "--", url, relativo],
            Path(os.path.realpath(raiz)),
            params,
            conexion,
        )

    async def _push(self, params: dict, conexion: "Conexion") -> dict:
        repo = await self._repo(params)
        return self._lanzar(["push", "-u", "origin", "HEAD"], repo, params, conexion)

    async def _pull(self, params: dict, conexion: "Conexion") -> dict:
        repo = await self._repo(params)
        return self._lanzar(["pull", "--no-rebase"], repo, params, conexion)


def registrar(servidor: "Servidor") -> None:
    ModuloGit(servidor).registrar()
