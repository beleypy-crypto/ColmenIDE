"""Línea de comandos: python -m puente --token-archivo RUTA [opciones]."""

import argparse
import asyncio
import errno
import logging
import os
import signal
import stat
import sys
from pathlib import Path

from puente import VERSION
from puente.servidor import Config, Servidor

log = logging.getLogger("puente")


def _leer_token(ruta: Path) -> str | None:
    try:
        modo = ruta.stat().st_mode
        if modo & 0o077:
            print(
                f"El archivo de token {ruta} tiene permisos de grupo u otros; "
                "usa chmod 600.",
                file=sys.stderr,
            )
            return None
        if not stat.S_ISREG(modo):
            print(f"{ruta} no es un archivo.", file=sys.stderr)
            return None
        token = ruta.read_text(encoding="utf-8").strip()
    except OSError as e:
        print(f"No se puede leer el archivo de token {ruta}: {e.strerror}.", file=sys.stderr)
        return None
    if not token:
        print(f"El archivo de token {ruta} está vacío.", file=sys.stderr)
        return None
    return token


def _escribir_pid(dir_estado: Path) -> None:
    """Guarda el pid propio (0600) para que quien actualice el puente pueda pararlo."""
    destino = dir_estado / "puente.pid"
    temporal = dir_estado / f".puente-pid-{os.getpid()}.tmp"
    fd = os.open(temporal, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as f:
        f.write(f"{os.getpid()}\n")
    os.replace(temporal, destino)


def _quitar_pid(dir_estado: Path) -> None:
    """Borra puente.pid solo si contiene el pid de este proceso."""
    destino = dir_estado / "puente.pid"
    try:
        if destino.read_text().strip() == str(os.getpid()):
            destino.unlink()
    except (OSError, ValueError):
        pass


async def _servir(config: Config) -> int:
    servidor = Servidor(config)
    try:
        puerto = await servidor.iniciar()
    except OSError as e:
        if e.errno == errno.EADDRINUSE:
            print(f"El puerto {config.puerto} ya está en uso.", file=sys.stderr)
            return 3
        print(f"No se pudo iniciar el servidor: {e}", file=sys.stderr)
        return 1
    parar = asyncio.Event()
    servidor.al_reposo = parar.set
    bucle = asyncio.get_running_loop()
    for senal in (signal.SIGTERM, signal.SIGINT):
        bucle.add_signal_handler(senal, parar.set)
    _escribir_pid(config.dir_estado)
    log.info(
        "puente %s iniciado: puerto %d, raíz %s", VERSION, puerto, config.raiz
    )
    print(f"puente {VERSION} escuchando en 127.0.0.1:{puerto}", flush=True)
    try:
        await parar.wait()
        log.info("Parando el puente")
        await servidor.detener()
    finally:
        _quitar_pid(config.dir_estado)
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="puente")
    parser.add_argument("--token-archivo", type=Path, required=True)
    parser.add_argument("--puerto", type=int, default=48765)
    parser.add_argument("--raiz", type=Path, default=Path("~/proyectos"))
    parser.add_argument("--dir-estado", type=Path, default=Path("~/.puente"))
    parser.add_argument(
        "--gracia-lsp", type=float, default=90.0,
        help="segundos que se conserva un servidor de lenguaje tras caerse la conexión de la app",
    )
    parser.add_argument(
        "--reposo", type=float, default=0.0,
        help="si es mayor que 0, el puente se apaga solo tras estos segundos sin clientes ni procesos",
    )
    parser.add_argument("--version", action="version", version=f"puente {VERSION}")
    try:
        args = parser.parse_args(argv)
    except SystemExit as e:
        return e.code if isinstance(e.code, int) else 2
    if not 0 <= args.puerto <= 65535:
        print("El puerto debe estar entre 0 y 65535.", file=sys.stderr)
        return 2
    token = _leer_token(args.token_archivo.expanduser())
    if token is None:
        return 4
    logging.basicConfig(
        stream=sys.stderr, level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s"
    )
    config = Config(
        token=token,
        raiz=args.raiz.expanduser(),
        dir_estado=args.dir_estado.expanduser(),
        puerto=args.puerto,
        gracia_lsp=max(0.0, args.gracia_lsp),
        reposo=max(0.0, args.reposo),
    )
    return asyncio.run(_servir(config))


if __name__ == "__main__":
    sys.exit(main())
