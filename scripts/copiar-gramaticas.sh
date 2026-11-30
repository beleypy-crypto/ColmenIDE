#!/usr/bin/env bash
# Copia gramáticas y temas TextMate (paquetes npm tm-grammars y tm-themes, MIT)
# y las configuraciones de lenguaje propias (app/textmate/) a <destino>, y
# genera <destino>/languages.json para Sora. Uso: copiar-gramaticas.sh <destino>
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DESTINO="$1"
FUENTE="$RAIZ/app/textmate"
GRAMATICAS=(python regexp javascript jsx typescript tsx java c cpp cpp-macro rust html css scss
  json jsonc markdown shellscript toml yaml xml make cmake dotenv sql ini diff)
# Temas de toda la app (interfaz, editor y terminal). Todos MIT o Apache-2.0 (aurora-x es GPL: no).
TEMAS=(dark-plus light-plus monokai dracula one-dark-pro github-dark github-dark-high-contrast tokyo-night nord
  solarized-dark catppuccin-mocha gruvbox-dark-medium night-owl material-theme-ocean ayu-dark rose-pine
  synthwave-84 vesper min-dark github-light github-light-high-contrast solarized-light one-light
  catppuccin-latte gruvbox-light-medium ayu-light rose-pine-dawn min-light)

temporal="$(mktemp -d)"
trap 'rm -rf "$temporal"' EXIT
(cd "$temporal" && npm pack --silent tm-grammars@1.32.22 tm-themes@1.12.12 firacode@6.2.0 > /dev/null)
mkdir -p "$temporal/gramaticas" "$temporal/temas"
tar xzf "$temporal/tm-grammars-1.32.22.tgz" -C "$temporal/gramaticas"
tar xzf "$temporal/tm-themes-1.12.12.tgz" -C "$temporal/temas"
mkdir -p "$temporal/fuentes"
tar xzf "$temporal/firacode-6.2.0.tgz" -C "$temporal/fuentes"

rm -rf "$DESTINO"
mkdir -p "$DESTINO/grammars" "$DESTINO/themes"
for g in "${GRAMATICAS[@]}"; do
  cp "$temporal/gramaticas/package/grammars/$g.json" "$DESTINO/grammars/"
done
for t in "${TEMAS[@]}"; do
  cp "$temporal/temas/package/themes/$t.json" "$DESTINO/themes/"
done
# Fira Code (SIL OFL 1.1): letra con ligaduras para el editor y la terminal.
mkdir -p "$DESTINO/fonts"
cp "$temporal/fuentes/package/distr/ttf/FiraCode-Regular.ttf" "$DESTINO/fonts/"
cp -r "$FUENTE/." "$DESTINO/"

python3 - "$DESTINO" "${GRAMATICAS[@]}" <<'PY'
import json, sys
from pathlib import Path
destino = Path(sys.argv[1])
# Configuración de lenguaje (llaves, comentarios, cierres) de cada gramática.
CONFIG = {
    "python": "python", "javascript": "javascript", "jsx": "javascript", "typescript": "javascript",
    "tsx": "javascript", "java": "java", "c": "cpp", "cpp": "cpp", "rust": "rust", "html": "html",
    "xml": "html", "css": "css", "scss": "css", "json": "json", "jsonc": "json", "markdown": "markdown",
    "shellscript": "almohadilla", "toml": "almohadilla", "yaml": "almohadilla", "make": "almohadilla",
    "cmake": "almohadilla", "dotenv": "almohadilla", "sql": "sql", "ini": "ini",
}
lenguajes = []
for nombre in sys.argv[2:]:
    ruta = f"textmate/grammars/{nombre}.json"
    alcance = json.loads((destino / "grammars" / f"{nombre}.json").read_text())["scopeName"]
    entrada = {"grammar": ruta, "name": nombre, "scopeName": alcance}
    if nombre in CONFIG:
        entrada["languageConfiguration"] = f"textmate/{CONFIG[nombre]}/language-configuration.json"
    lenguajes.append(entrada)
(destino / "languages.json").write_text(json.dumps({"languages": lenguajes}, indent=2) + "\n")
PY
