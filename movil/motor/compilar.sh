#!/bin/sh
# Compila la mesa para el móvil. Uso: compilar.sh <motor.jar> <carpeta de clases>
set -e
M=$1; O=$2; cd "$(dirname "$0")/../.."; rm -rf "$O"; mkdir -p "$O/http" "$O/mesa"
# Sin el módulo jdk.httpserver, para que se use el servidor de movil/motor/http, que es el que irá en Android
L="--release 17 --limit-modules java.base,java.desktop,java.logging,java.xml,java.sql,java.management"
javac -nowarn $L -d "$O/http" $(find movil/motor/http -name '*.java')
javac -nowarn $L -d "$O/mesa" -cp "$O/http:$M" src/cuartasilla/Comun.java src/cuartasilla/Card.java src/cuartasilla/CardDb.java src/cuartasilla/Deck.java src/cuartasilla/Rules.java src/cuartasilla/Json.java src/mesa/*.java movil/motor/java/cuartasilla/*.java
