#!/usr/bin/env bash
# Läuft im Emulator-Job: erst der Durchlauf mit der Debug-APK, dann ein Start der echten Release-APK.
set -x
P=de.timofiedler.kratzkonto
mkdir -p bilder
adb shell settings put global hide_error_dialogs 1
adb shell setprop persist.sys.timezone Europe/Berlin
sleep 20 # Der Emulator ist nach dem Booten noch eine Weile mit sich selbst beschäftigt
adb install -g app/build/outputs/apk/debug/app-debug.apk
adb install -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
timeout 420 adb shell am instrument -w -e server http://10.0.2.2:2586 $P.test/androidx.test.runner.AndroidJUnitRunner | tee test.txt
timeout 60 adb pull /sdcard/Android/data/$P/files/. bilder/
timeout 60 adb logcat -d -t 3000 > bilder/logcat.txt
grep -E "FATAL|AndroidRuntime" -A 25 bilder/logcat.txt | head -80
grep -q "^OK (" test.txt || exit 1

adb uninstall $P.test; adb uninstall $P
adb install -g release-probe.apk || exit 1
adb logcat -c
adb shell am start -W -n $P/.MainActivity
sleep 6
adb exec-out screencap -p > bilder/release.png
adb logcat -d | grep -A 25 "FATAL EXCEPTION" && exit 1
adb shell pidof $P
