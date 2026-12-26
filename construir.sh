#!/bin/sh
# Compila cuarta-silla.jar. Necesita un JDK 17 o posterior y el jar de Forge:
#   ./construir.sh /ruta/a/forge/forge-gui-desktop-2.0.16-jar-with-dependencies.jar
set -e
[ -n "$1" ] || { echo "Uso: ./construir.sh <jar de Forge 2.0.16>"; exit 1; }
FORGE="$1"; case "$FORGE" in /*) ;; *) FORGE="$PWD/$FORGE" ;; esac
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/web
javac --release 17 -d build -cp "$FORGE" src/cuartasilla/*.java src/mesa/*.java
cp web/* build/web/
jar --create --file cuarta-silla.jar --main-class cuartasilla.App -C build .
