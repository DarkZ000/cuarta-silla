#!/bin/bash
# Prueba la app en un Android simulado y deja el resultado en una carpeta. Uso: emulador.sh <apk> <mazo.dck> <carpeta del informe>
APK=$1 MAZO=$2 I=$3 P=es.cuartasilla.pruebas D=$(cd "$(dirname "$0")" && pwd); mkdir -p "$I"; export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"; FALLOS=0
foto() { adb exec-out screencap -p > "$I/$1.png"; }
memoria() { adb shell dumpsys meminfo "$P:motor" | grep -E "Dalvik Heap|Native Heap|TOTAL PSS|TOTAL:" ; }
echo "== Preparando Android simulado"
(yes || true) | sdkmanager "system-images;android-34;default;x86_64" "platform-tools" "emulator" >/dev/null 2>&1; echo no | avdmanager create avd -n movil -k "system-images;android-34;default;x86_64" -d pixel_5 --force >/dev/null 2>&1
printf 'hw.ramSize=4096\nvm.heapSize=512\ndisk.dataPartition.size=4G\nhw.keyboard=yes\n' >> ~/.android/avd/movil.avd/config.ini
emulator -avd movil -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > "$I/emulador.txt" 2>&1 &
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { echo "El Android simulado no arranca"; tail -20 "$I/emulador.txt"; exit 1; }
adb shell getprop ro.build.version.release; adb shell getprop dalvik.vm.heapsize; adb logcat -G 8M; adb logcat -c
echo "== Instalando"; adb install -r "$APK" || exit 1
echo "== Abriendo la app"; adb shell am start -W -n "$P/cuartasilla.movil.Principal"; sleep 15; foto 1-inicio
echo "== Partida jugada desde fuera"; adb forward tcp:36743 tcp:36743; adb shell am start -n "$P/cuartasilla.movil.Principal" --es prueba motor
timeout 520 python3 "$D/jugar.py" 36743 480 "$MAZO" || FALLOS=1; memoria; foto 2-motor
echo "== Partida desde la propia app"; adb shell am force-stop "$P"; sleep 2; adb shell am start -W -n "$P/cuartasilla.movil.Principal" --es prueba ui; for n in 20 60 100; do sleep 30; foto "3-partida-$n"; done; memoria
echo "== Botón Atrás"; adb shell input keyevent 4; sleep 4; foto 4-atras
echo "== Registro"; adb logcat -d -v time > "$I/logcat.txt"; grep -E "CuartaSilla|AndroidRuntime|FATAL|OutOfMemory|lowmemory.*cuartasilla|chromium.*CONSOLE" "$I/logcat.txt" | tail -60
adb emu kill >/dev/null 2>&1; exit $FALLOS
