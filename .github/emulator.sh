#!/usr/bin/env bash
# Läuft im Emulator-Job: erst das Update von 1.0.0, dann der Durchlauf mit der Debug-APK, dann die echte Release-APK.
set -x
P=de.timofiedler.kratzkonto
APK=app/build/outputs/apk
mkdir -p bilder

# Stürzt der Emulator ab, wartet adb sonst ewig auf ihn.
adb() { timeout "${ZEIT:-90}" adb "$@"; }
da() { # Lebt der Emulator noch?
  [ "$(ZEIT=15 adb shell echo da | tr -d '\r')" = da ] && return
  echo "::error::Der Emulator ist abgestürzt"
  free -m; pgrep -af qemu | cut -c1-120; sudo dmesg | grep -iE "oom|killed|segfault|qemu" | tail
  exit 1
}

(set +x; while sleep 20; do echo "$(date +%T) $(free -m | awk '/Mem/{print "frei " $7 " MB"}'), Emulator $(ps -C qemu-system-x86_64-headless,qemu-system-x86_64 -o rss= | awk '{s+=$1} END {print int(s/1024)}') MB"; done > bilder/speicher.txt) &
trap "kill $!" EXIT

adb shell settings put global hide_error_dialogs 1
adb shell setprop persist.sys.timezone Europe/Berlin
sleep 20 # Der Emulator ist nach dem Booten noch eine Weile mit sich selbst beschäftigt

test_laufen() { # Datei, Zeitlimit, Rest an am instrument
  local aus=$1 zeit=$2; shift 2
  ZEIT=$zeit adb shell am instrument -w -e server http://10.0.2.2:2586 "$@" $P.test/androidx.test.runner.AndroidJUnitRunner | tee "$aus"
  da
  grep -q "^OK (" "$aus"
}
fehler=0

# 1. Konto mit 1.0.0 anlegen und benutzen, dann drüberinstallieren
adb install -g alt/$APK/debug/app-debug.apk
adb install -g alt/$APK/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
if test_laufen test-alt.txt 300 -e class $P.GesamtTest#einmalAllesDurch; then
  adb install -r -g $APK/debug/app-debug.apk || fehler=1
  adb install -r -g $APK/androidTest/debug/app-debug-androidTest.apk || fehler=1
  test_laufen test-update.txt 120 -e update ja -e class $P.UpdateTest || fehler=1
else
  fehler=1
fi
adb logcat -d -t 3000 > bilder/logcat-update.txt
adb pull /sdcard/Android/data/$P/files/20-nach-update.png bilder/
adb uninstall $P.test; adb uninstall $P

# 2. Alles einmal durchklicken
adb install -g $APK/debug/app-debug.apk
adb install -g $APK/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
test_laufen test.txt 600 || fehler=1
adb pull /sdcard/Android/data/$P/files/. bilder/
adb logcat -d -t 5000 > bilder/logcat.txt
grep -E "FATAL|AndroidRuntime" -A 25 bilder/logcat*.txt | head -80
adb uninstall $P.test; adb uninstall $P

# 3. Die veröffentlichte 1.0.0 und die neue Release-APK, beide mit demselben Probeschlüssel signiert
adb install -g alt-probe.apk || exit 1
adb shell am start -W -n $P/.MainActivity
sleep 4
adb install -r -g release-probe.apk || exit 1
adb logcat -c
adb shell am start -W -n $P/.MainActivity
sleep 6
adb exec-out screencap -p > bilder/release.png
adb logcat -d | grep -A 25 "FATAL EXCEPTION" && exit 1
adb shell dumpsys package $P | grep -E "versionName=1\.1\." || exit 1
adb shell pidof $P || exit 1
exit $fehler
