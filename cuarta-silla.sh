#!/bin/sh
cd "$(dirname "$0")" || exit 1
if ! command -v java >/dev/null 2>&1; then
  echo "Falta Java 17 o posterior. En Arch: sudo pacman -S jre-openjdk    En Debian o Ubuntu: sudo apt install default-jre"
  exit 1
fi
exec java -jar cuarta-silla.jar
