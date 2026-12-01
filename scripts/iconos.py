#!/usr/bin/env python3
"""Genera los iconos de la app (drawables vectoriales) desde Material Symbols.

Material Symbols (estilo «rounded», peso 400) es de Google, con licencia
Apache 2.0: https://github.com/google/material-design-icons. Se toma del
paquete npm @material-symbols/svg-400. Los XML generados se guardan en el
repositorio, así que compilar no necesita este guion ni internet.

Uso: python3 scripts/iconos.py [carpeta-del-paquete-descomprimido]
"""

import re
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

VERSION = "0.49.0"
ICONOS = [
    "add", "arrow_back", "arrow_downward", "arrow_upward", "check", "close",
    "cloud_download", "cloud_upload", "code", "content_copy", "content_paste",
    "create_new_folder", "delete", "draft", "drive_file_rename", "edit",
    "find_replace", "folder", "folder_open", "fork_right", "hub", "info",
    "keyboard_arrow_down", "keyboard_arrow_right", "keyboard_hide", "menu",
    "more_vert", "note_add", "open_in_browser", "play_arrow", "redo", "refresh",
    "save", "search", "settings", "stop", "sync", "terminal", "undo", "warning",
    "commit", "public", "extension", "download", "upload", "history", "smart_toy", "send", "alternate_email",
    "description", "manage_search", "data_object", "arrow_outward", "travel_explore", "comment",
    "format_align_left", "sort_by_alpha", "build", "inventory_2", "palette", "text_fields", "language", "bug_report",
]
DESTINO = Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"


def paquete() -> Path:
    if len(sys.argv) > 1:
        return Path(sys.argv[1])
    temporal = Path(tempfile.mkdtemp())
    subprocess.run(
        ["npm", "pack", "--silent", f"@material-symbols/svg-400@{VERSION}"],
        cwd=temporal, check=True, stdout=subprocess.DEVNULL,
    )
    tgz = next(temporal.glob("*.tgz"))
    with tarfile.open(tgz) as t:
        t.extractall(temporal, filter="data")
    return temporal / "package"


def vector(svg: str) -> str:
    caminos = re.findall(r'<path d="([^"]+)"', svg)
    if not caminos or 'viewBox="0 -960 960 960"' not in svg:
        raise SystemExit("SVG inesperado")
    paths = "\n".join(
        f'        <path android:fillColor="#FFFFFFFF" android:pathData="{d}" />' for d in caminos
    )
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Material Symbols (Apache 2.0). Generado por scripts/iconos.py; no editar. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp"\n    android:height="24dp"\n'
        '    android:viewportWidth="960"\n    android:viewportHeight="960">\n'
        '    <group android:translateY="960">\n'
        f"{paths}\n"
        "    </group>\n</vector>\n"
    )


def main() -> None:
    origen = paquete() / "rounded"
    DESTINO.mkdir(parents=True, exist_ok=True)
    for nombre in ICONOS:
        svg = (origen / f"{nombre}.svg").read_text()
        (DESTINO / f"ic_{nombre}.xml").write_text(vector(svg))
    print(f"{len(ICONOS)} iconos en {DESTINO}")


if __name__ == "__main__":
    main()
