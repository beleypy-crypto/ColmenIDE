"""Empaqueta el puente en un único ejecutable ``puente.pyz`` (zipapp).

Uso: python tools/empaquetar.py [--salida RUTA]   (por defecto dist/puente.pyz)
"""

import argparse
import shutil
import sys
import tempfile
import zipapp
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
FUENTES = RAIZ / "src" / "puente"


def empaquetar(salida: Path) -> Path:
    salida.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        etapa = Path(tmp) / "app"
        shutil.copytree(
            FUENTES, etapa / "puente", ignore=shutil.ignore_patterns("__pycache__", "*.pyc")
        )
        zipapp.create_archive(
            etapa,
            salida,
            interpreter="/usr/bin/env python3",
            main="puente.__main__:main",
            compressed=True,
        )
    salida.chmod(0o755)
    return salida


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--salida", type=Path, default=RAIZ / "dist" / "puente.pyz")
    args = parser.parse_args(argv)
    destino = empaquetar(args.salida)
    print(f"{destino} ({destino.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
