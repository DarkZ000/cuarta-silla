#!/bin/sh
# Fabrica CuartaSilla.apk sin Android Studio. Necesita un JDK 17, la carpeta de Forge y una carpeta con:
#   aapt2, android.jar (API 34), r8.jar y apksig.jar (herramientas públicas de Android)
# Uso: movil/construir-apk.sh <carpeta de herramientas> <carpeta res de Forge>
set -e
[ -n "$2" ] || { echo "Uso: $0 <herramientas> <res de Forge>"; exit 1; }
SDK=$(cd "$1" && pwd); RES=$(cd "$2" && pwd); cd "$(dirname "$0")"; RAIZ=$(cd .. && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
V=$(sed -n 's/.*VERSION = "\([0-9.]*\)".*/\1/p' "$RAIZ/src/cuartasilla/App.java"); N=$(echo "$V" | awk -F. '{print $1*10000+$2*100+$3}')
[ -f "$RAIZ/cuarta-silla.jar" ] || { echo "Compila antes el launcher con construir.sh"; exit 1; }
mkdir -p "$T/x" "$T/a/web" "$T/c" "$T/d" "$T/f"
javac --release 17 -d "$T/x" -cp "$RAIZ/cuarta-silla.jar" Exportar.java
java -cp "$T/x:$RAIZ/cuarta-silla.jar" cuartasilla.Exportar "$RES" "$T/a/web/cartas.json"
cp "$RAIZ/web/estilo.css" "$RAIZ/web/app.js" "$RAIZ/web/icono.svg" "$RAIZ/web/reglas.json" "$RAIZ/web/firma.pub" "$RAIZ"/web/*.woff2 "$T/a/web/"; cp web/index.html web/nucleo.js "$T/a/web/"; sed "s/%VERSION%/$V/" web/movil.js > "$T/a/web/movil.js"
"$SDK/aapt2" compile --dir res -o "$T/res.zip"
"$SDK/aapt2" link -o "$T/base.apk" -I "$SDK/android.jar" --manifest AndroidManifest.xml -A "$T/a" --min-sdk-version 26 --target-sdk-version 34 --version-code "$N" --version-name "$V" "$T/res.zip"
javac -nowarn -source 8 -target 8 -encoding UTF-8 -bootclasspath "$SDK/android.jar" -d "$T/c" java/cuartasilla/movil/*.java 2>&1 | grep -v "^warning\|^Note\|Picked up\|^[0-9]* warning" || true
# Java 21 añade un atributo opcional que los D8 antiguos no entienden: se le cambia el nombre y se ignora
find "$T/c" -name '*.class' -exec perl -pi -e 's/MethodParameters/XethodParameters/g' {} +
java -cp "$SDK/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$SDK/android.jar" --output "$T/d" $(find "$T/c" -name '*.class')
(cd "$T/d" && jar uf "$T/base.apk" classes.dex)
javac -nowarn -d "$T/f" -cp "$SDK/apksig.jar" Firmar.java
[ -f firma.p12 ] || [ -z "$CI" ] || { echo "Falta firma.p12"; exit 1; }
[ -f firma.p12 ] || keytool -genkeypair -keystore firma.p12 -storetype PKCS12 -storepass cuartasilla -alias cuartasilla -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=Cuarta Silla" 2>/dev/null
java -cp "$SDK/apksig.jar:$T/f" Firmar "$T/base.apk" firma.p12 "$RAIZ/CuartaSilla.apk"
