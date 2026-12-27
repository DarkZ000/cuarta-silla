#!/bin/sh
# Fabrica CuartaSilla.apk sin Android Studio. Necesita un JDK 17, la carpeta de Forge y una carpeta con:
#   aapt2, android.jar (API 34), r8.jar y apksig.jar (herramientas públicas de Android)
# Uso: movil/construir-apk.sh <carpeta de herramientas> <carpeta res de Forge>
set -e
[ -n "$2" ] || { echo "Uso: $0 <herramientas> <res de Forge>"; exit 1; }
[ -z "$MOTOR" ] || MOTOR=$(cd "$(dirname "$MOTOR")" && pwd)/$(basename "$MOTOR")
SDK=$(cd "$1" && pwd); RES=$(cd "$2" && pwd); cd "$(dirname "$0")"; RAIZ=$(cd .. && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
V=$(sed -n 's/.*VERSION = "\([0-9.]*\)".*/\1/p' "$RAIZ/src/cuartasilla/App.java"); N=$(echo "$V" | awk -F. '{print $1*10000+$2*100+$3}')
[ -f "$RAIZ/cuarta-silla.jar" ] || { echo "Compila antes el launcher con construir.sh"; exit 1; }
mkdir -p "$T/x" "$T/a/web" "$T/c" "$T/d" "$T/f"
javac --release 17 -d "$T/x" -cp "$RAIZ/cuarta-silla.jar" Exportar.java
java -cp "$T/x:$RAIZ/cuarta-silla.jar" cuartasilla.Exportar "$RES" "$T/a/web/cartas.json"; gzip -9nc "$T/a/web/cartas.json" > "$RAIZ/cartas.json.gz" # para la versión web
cp "$RAIZ/web/estilo.css" "$RAIZ/web/app.js" "$RAIZ/web/cuenta.js" "$RAIZ/web/icono.svg" "$RAIZ/web/reglas.json" "$RAIZ/web/firma.pub" "$RAIZ/web/cambios.json" "$RAIZ"/web/*.woff2 "$T/a/web/"; cp web/index.html web/nucleo.js "$T/a/web/"; sed "s/%VERSION%/$V/" web/movil.js > "$T/a/web/movil.js"
# Con MOTOR=<motor.jar de filtrar.py> la app lleva dentro el motor de reglas. Con PRUEBAS=1 sale además como app aparte, para probarla
M=AndroidManifest.xml; SALE="$RAIZ/CuartaSilla.apk"; cp -r java "$T/java"; cp -r res "$T/res"
if [ -n "$MOTOR" ]; then
  M="$T/AndroidManifest.xml"; cp motor/android/*.java "$T/java/cuartasilla/movil/"
  sed -e 's/<application /<application android:largeHeap="true" /' -e 's#</application>#<service android:name="cuartasilla.movil.Motor" android:process=":motor" android:exported="false" android:foregroundServiceType="specialUse"><property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="Mantiene abierta la mesa de una partida con amigos"/></service></application>#' AndroidManifest.xml > "$M"
  motor/compilar.sh "$MOTOR" "$T/m"; python3 motor/datos.py "$RES" "$T/a/datos.zip"; mkdir -p "$T/raiz"; cp -r "$RAIZ/web" "$T/raiz/web"
fi
if [ -n "$PRUEBAS" ]; then
  SALE="$RAIZ/CuartaSillaPruebas.apk"; sed 's/package="es.cuartasilla.movil"/package="es.cuartasilla.pruebas"/' "$M" > "$T/pruebas.xml"; M="$T/pruebas.xml"
  sed -i -e 's#>Cuarta Silla<#>Cuarta Silla Pruebas<#' -e 's/#0c2620/#5a2a16/' "$T/res/values/valores.xml"
fi
"$SDK/aapt2" compile --dir "$T/res" -o "$T/res.zip"
"$SDK/aapt2" link -o "$T/base.apk" -I "$SDK/android.jar" --manifest "$M" -A "$T/a" --min-sdk-version 26 --target-sdk-version 34 --version-code "$N" --version-name "$V" "$T/res.zip"
javac -nowarn -source 8 -target 8 -encoding UTF-8 -bootclasspath "$SDK/android.jar" $([ -z "$MOTOR" ] || echo "-cp $T/m/mesa") -d "$T/c" "$T"/java/cuartasilla/movil/*.java 2>&1 | grep -v "^warning\|^Note\|Picked up\|^[0-9]* warning" || true
# Java 21 añade un atributo opcional que los D8 antiguos no entienden: se le cambia el nombre y se ignora
find "$T/c" -name '*.class' -exec perl -pi -e 's/MethodParameters/XethodParameters/g' {} +
if [ -n "$MOTOR" ]; then (cd "$T/m" && jar cf "$T/mesa.jar" -C mesa . -C http .); (cd "$T/c" && jar cf "$T/app.jar" .); set -- "$T/app.jar" "$T/mesa.jar" "$MOTOR"; else set -- $(find "$T/c" -name '*.class'); fi
java -Xmx3g -cp "$SDK/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$SDK/android.jar" --output "$T/d" "$@" > "$T/d8.txt" 2>&1 || { grep -v "^Warning\|was not found\|Missing class" "$T/d8.txt" | tail -40; exit 1; }
(cd "$T/d" && ls && jar uf "$T/base.apk" classes*.dex); [ -z "$MOTOR" ] || (cd "$T/raiz" && jar uf "$T/base.apk" web)
javac -nowarn -d "$T/f" -cp "$SDK/apksig.jar" Firmar.java
[ -f firma.p12 ] || [ -z "$CI" ] || { echo "Falta firma.p12"; exit 1; }
[ -f firma.p12 ] || keytool -genkeypair -keystore firma.p12 -storetype PKCS12 -storepass cuartasilla -alias cuartasilla -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=Cuarta Silla" 2>/dev/null
java -cp "$SDK/apksig.jar:$T/f" Firmar "$T/base.apk" firma.p12 "$SALE"
