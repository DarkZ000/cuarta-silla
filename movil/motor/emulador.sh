#!/bin/bash
# Prueba la app en un Android simulado y deja el resultado en una carpeta. Uso: emulador.sh <apk de pruebas> <mazo.dck> <carpeta del informe>
# Con NORMAL=<apk normal> y ANTES=<apk publicado>, comprueba además que la nueva se instala encima de la anterior y se abre
APK=$1 MAZO=$2 I=$3 P=es.cuartasilla.pruebas D=$(cd "$(dirname "$0")" && pwd); mkdir -p "$I"; export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"; FALLOS=0; export ANDROID_AVD_HOME=/tmp/avd; mkdir -p /tmp/avd
foto() { adb exec-out screencap -p > "$I/$1.png"; }
memoria() { adb shell dumpsys meminfo "$P:motor" | grep -E "Dalvik Heap|Native Heap|TOTAL PSS|TOTAL:" ; }
echo "== Preparando Android simulado"
(yes 2>/dev/null || true) | sdkmanager "system-images;android-34;default;x86_64" "platform-tools" "emulator" >/dev/null 2>&1; sdkmanager --list_installed 2>/dev/null | grep -i "system-images\|emulator"
echo no | avdmanager create avd -n movil -k "system-images;android-34;default;x86_64" -d pixel_5 --force 2>&1 | tail -3
printf 'hw.ramSize=4096\nvm.heapSize=512\ndisk.dataPartition.size=4G\nhw.keyboard=yes\n' >> /tmp/avd/movil.avd/config.ini || { echo "No se ha podido crear el móvil"; ls -R /tmp/avd ~/.android 2>/dev/null | head -20; exit 1; }
emulator -avd movil -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > "$I/emulador.txt" 2>&1 &
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { echo "El Android simulado no arranca"; tail -20 "$I/emulador.txt"; ls -l /dev/kvm; exit 1; }
adb shell getprop ro.build.version.release; adb shell getprop dalvik.vm.heapsize; adb logcat -G 8M; adb logcat -c
echo "== Instalando"; adb install -r "$APK" || exit 1
echo "== Abriendo la app"; adb shell am start -W -n "$P/cuartasilla.movil.Principal"; sleep 15; foto 1-inicio
echo "== Partida jugada desde fuera"; adb forward tcp:36743 tcp:36743; adb shell am start -n "$P/cuartasilla.movil.Principal" --es prueba motor
timeout 520 python3 "$D/jugar.py" 36743 480 "$MAZO" || FALLOS=1; memoria; foto 2-motor
echo "== Mesa para amigos, con la app en segundo plano"; adb shell am force-stop "$P"; sleep 2; adb shell pm grant "$P" android.permission.POST_NOTIFICATIONS; adb shell am start -W -n "$P/cuartasilla.movil.Principal" --es prueba mesa; sleep 6; adb shell input keyevent 3
timeout 300 python3 "$D/jugar.py" 36743 260 "$MAZO" mesa || FALLOS=1; memoria
# Sin una cuenta de verdad, el puente tiene que contestar que no: así se sabe que la conexión segura llega hasta él
adb logcat -d | grep "puente:" | tail -3; adb logcat -d | grep -q "puente: Entra otra vez" || { echo "El móvil no llega al puente"; FALLOS=1; }
adb shell cmd statusbar expand-notifications; sleep 3; foto 2b-aviso; adb shell cmd statusbar collapse
adb shell dumpsys activity services "$P" | grep -E "isForeground|foregroundServiceType" | head -3; adb shell am start -W -n "$P/cuartasilla.movil.Principal" --es prueba cierra; sleep 12; [ -z "$(adb shell pidof "$P:motor")" ] || { echo "La mesa no se cierra"; FALLOS=1; }
echo "== Partida desde la propia app"; adb shell am force-stop "$P"; sleep 2; adb shell am start -W -n "$P/cuartasilla.movil.Principal" --es prueba ui; for n in 20 60 100; do sleep 30; foto "3-partida-$n"; done; memoria
echo "== Botón Atrás"; adb shell input keyevent 4; sleep 4; foto 4-atras
if [ -n "$NORMAL" ]; then
  echo "== La versión normal, encima de la publicada"; N=es.cuartasilla.movil; adb shell am force-stop "$P"
  adb install "$ANTES" && adb shell am start -W -n "$N/cuartasilla.movil.Principal" && sleep 10 && adb install -r "$NORMAL" || FALLOS=1
  adb shell am start -W -n "$N/cuartasilla.movil.Principal"; sleep 15; foto 5-normal; adb shell dumpsys package "$N" | grep -m1 versionName
  [ -n "$(adb shell pidof "$N")" ] || { echo "La versión normal no se queda abierta"; FALLOS=1; }
fi
echo "== Registro"; adb logcat -d -v time > "$I/logcat.txt"; grep -E "CuartaSilla|AndroidRuntime|FATAL|OutOfMemory|lowmemory.*cuartasilla|chromium.*CONSOLE" "$I/logcat.txt" | tail -60
grep -q "FATAL EXCEPTION" "$I/logcat.txt" && grep -A3 "FATAL EXCEPTION" "$I/logcat.txt" | grep -q "Process: es.cuartasilla" && { echo "La app se ha cerrado con un error"; FALLOS=1; }
adb emu kill >/dev/null 2>&1; exit $FALLOS
