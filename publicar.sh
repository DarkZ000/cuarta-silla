#!/bin/sh
# Prepara una versión para GitHub y, si se pide, la publica.
#   ./publicar.sh "Qué cambia en esta versión"            deja los ficheros en publicacion/
#   ./publicar.sh "Qué cambia en esta versión" --subir    además crea la publicación con gh
# Antes hay que compilar con construir.sh y movil/construir-apk.sh. Necesita movil/firma.p12, que nunca se sube al repositorio.
set -e
[ -n "$1" ] || { echo 'Uso: ./publicar.sh "notas" [--subir]'; exit 1; }
cd "$(dirname "$0")"; V=$(sed -n 's/.*VERSION = "\([0-9.]*\)".*/\1/p' src/cuartasilla/App.java); P=publicacion
for f in cuarta-silla.jar CuartaSilla.apk cartas.json.gz movil/firma.p12; do [ -f "$f" ] || { echo "Falta $f"; exit 1; }; done
python3 cambios.py --comprueba; rm -rf "$P"; mkdir -p "$P/cuarta-silla"; cp cuarta-silla.jar CuartaSilla.apk cartas.json.gz "$P/"
cp cuarta-silla.jar cuarta-silla.sh cuarta-silla.bat LEEME.md LICENSE "$P/cuarta-silla/"; (cd "$P" && zip -qr cuarta-silla.zip cuarta-silla && rm -r cuarta-silla)
suma() { sha256sum "$1" | cut -d' ' -f1; }
NOTAS=$(printf '%s' "$1" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))')
printf '{"version": "%s", "fecha": "%s", "jar": "%s", "apk": "%s", "notas": %s}\n' "$V" "$(date +%F)" "$(suma $P/cuarta-silla.jar)" "$(suma $P/CuartaSilla.apk)" "$NOTAS" > "$P/version.json"
K=$(mktemp); trap 'rm -f "$K"' EXIT; openssl pkcs12 -in movil/firma.p12 -passin pass:cuartasilla -nodes -nocerts 2>/dev/null | openssl rsa -out "$K" 2>/dev/null
openssl dgst -sha256 -sign "$K" "$P/version.json" | base64 > "$P/version.json.sig"
base64 -d < web/firma.pub > "$K.pub"; base64 -d "$P/version.json.sig" > "$K.sig"; openssl dgst -sha256 -verify "$K.pub" -keyform DER -signature "$K.sig" "$P/version.json"; rm -f "$K.pub" "$K.sig"
echo "Versión $V preparada en $P/"
if [ "$2" = "--subir" ]; then gh release create "v$V" "$P"/* --title "Cuarta Silla $V" --notes "$1"; fi
