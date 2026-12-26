@echo off
chcp 65001 >nul
cd /d "%~dp0"
java -version >nul 2>nul
if errorlevel 1 (
  echo Falta Java 17 o posterior. Descargalo de https://adoptium.net y vuelve a abrir este fichero.
  pause
  exit /b 1
)
java -jar cuarta-silla.jar
pause
