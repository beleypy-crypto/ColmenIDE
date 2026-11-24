#!/usr/bin/env bash
# Instala el SDK de Android necesario para compilar la app y escribe
# local.properties en la raíz del repositorio. Se puede ejecutar varias veces.
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HERRAMIENTAS="commandlinetools-linux-16111833_latest.zip"
PAQUETES=("platform-tools" "platforms;android-37.2" "build-tools;37.0.0")

if [ ! -d "$ANDROID_HOME/platforms/android-37.2" ]; then
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
    temporal="$(mktemp -d)"
    trap 'rm -rf "$temporal"' EXIT
    curl -fsSL "https://dl.google.com/android/repository/$HERRAMIENTAS" -o "$temporal/herramientas.zip"
    unzip -q "$temporal/herramientas.zip" -d "$temporal"
    rm -rf "$ANDROID_HOME/cmdline-tools/latest"
    mv "$temporal/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
  fi
  sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
  yes | "$sdkmanager" --sdk_root="$ANDROID_HOME" --licenses > /dev/null || true
  "$sdkmanager" --sdk_root="$ANDROID_HOME" "${PAQUETES[@]}"
fi

printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$RAIZ/local.properties"
echo "SDK de Android listo en $ANDROID_HOME"
