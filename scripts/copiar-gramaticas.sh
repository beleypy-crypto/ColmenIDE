#!/usr/bin/env bash
# Copia las gramáticas y el tema TextMate (de npm) y las configuraciones de
# lenguaje propias a los assets de la prueba de editores. Idempotente.
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DESTINO="$RAIZ/prueba-editores/src/main/assets/textmate"
FUENTE="$RAIZ/prueba-editores/assets-fuente/textmate"
GRAMATICAS=(python javascript java cpp cpp-macro c rust)

temporal="$(mktemp -d)"
trap 'rm -rf "$temporal"' EXIT
(cd "$temporal" && npm pack --silent tm-grammars@1.32.22 tm-themes@1.12.12 > /dev/null)
mkdir -p "$temporal/gramaticas" "$temporal/temas"
tar xzf "$temporal/tm-grammars-1.32.22.tgz" -C "$temporal/gramaticas"
tar xzf "$temporal/tm-themes-1.12.12.tgz" -C "$temporal/temas"

rm -rf "$DESTINO"
mkdir -p "$DESTINO/grammars" "$DESTINO/themes"
for g in "${GRAMATICAS[@]}"; do
  cp "$temporal/gramaticas/package/grammars/$g.json" "$DESTINO/grammars/"
done
cp "$temporal/temas/package/themes/dark-plus.json" "$DESTINO/themes/"
cp -r "$FUENTE/." "$DESTINO/"
