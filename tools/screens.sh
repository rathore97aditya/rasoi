#!/bin/bash
# Runs in GitHub's build machine only: starts an Android emulator, installs the app with made-up
# data and takes pictures of the Week screen, so a change of look can be seen before it ships.
set -euxo pipefail
apk=app/build/outputs/apk/debug/app-debug.apk
image='system-images;android-34;google_apis;x86_64'
sdk=$ANDROID_HOME
tools=$sdk/cmdline-tools/latest/bin
# The tool that makes the virtual phone and the emulator must agree on where it lives.
export ANDROID_AVD_HOME=$HOME/.android/avd
mkdir -p "$ANDROID_AVD_HOME"
trap 'tail -40 /tmp/emulator.log || true' EXIT

yes | $tools/sdkmanager --licenses > /dev/null || true
$tools/sdkmanager --install emulator platform-tools "$image" > /dev/null
echo no | $tools/avdmanager create avd -n screens -k "$image" -d pixel_6 --force
$sdk/emulator/emulator -avd screens -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect > /tmp/emulator.log 2>&1 &
adb=$sdk/platform-tools/adb
timeout 300 $adb wait-for-device
timeout 300 bash -c "until [ \"\$($adb shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 3; done"
sleep 30
$adb shell settings put global window_animation_scale 0

$adb install "$apk"
$adb push /tmp/rasoi.json /data/local/tmp/rasoi.json
$adb shell run-as app.rasoi mkdir -p files
$adb shell run-as app.rasoi cp /data/local/tmp/rasoi.json files/rasoi.json
# This phone belongs to the first of the two made-up people.
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
$adb logcat -c

mkdir -p screens
shot() { $adb exec-out screencap -p > "screens/$1.png"; }
find_tap() {
    $adb shell rm -f /sdcard/ui.xml
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    set -- $($adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -m1 -i "$1" \
        | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
}
tap() { find_tap "content-desc=\"$1"; local r=$?; sleep 5; return $r; }
tapText() { find_tap " text=\"$1"; local r=$?; sleep 5; return $r; }
texts() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    echo "on screen $1: $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -o ' text="[^"]*[^"]"' | sed 's/ text=//' | head -80 | tr '\n' ' ')"; }
size() { $adb shell wm size $1; $adb shell wm density $2; }
open() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/.MainActivity; sleep "${1:-12}"; }
up() { $adb shell input swipe 540 1800 540 500 500; sleep 3; }
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><boolean name=\"soakAsked\" value=\"true\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
size 1080x2340 450
open 45
shot a1-week-unset; texts a1
tap "your targets" || true
shot a2-sheet-empty; texts a2
tapText "Edit my details" || true
shot a3-details
tap "Weight in kg" || true
$adb shell input text 70; sleep 2; $adb shell input keyevent BACK; sleep 2
tapText "SAVE" || tapText "Save" || true
shot a4-typed; texts a4
# The real question from Health Connect.
tapText "Connect Samsung Health" || true
sleep 6; shot b1-ask; texts b1
tapText "Allow all" || true
shot b2-allow-all; texts b2
tapText "Allow\"" || true
sleep 8; shot b3-after; texts b3
# Made-up readings, then read them.
for p in STEPS SLEEP HEART_RATE NUTRITION EXERCISE TOTAL_CALORIES_BURNED WEIGHT HEIGHT BODY_FAT BASAL_METABOLIC_RATE BLOOD_PRESSURE; do
    $adb shell pm grant app.rasoi android.permission.health.WRITE_$p || true
    $adb shell pm grant app.rasoi android.permission.health.READ_$p || true
done
$adb shell am start -n app.rasoi/.SeedHealthActivity; sleep 15
$adb logcat -d -s RasoiSeed || true
open 12
tap "your targets" || true
tapText "Read again" || { up; tapText "Read again" || true; }
sleep 20
$adb shell input keyevent BACK; sleep 3
shot c1-week-set; texts c1
tap "your targets" || true
shot c2-sheet; texts c2
up; shot c3-sheet-data; texts c3
up; shot c4-sheet-more; texts c4
up; shot c5-sheet-end; texts c5
$adb shell input keyevent BACK; sleep 3
tap "Sync" || true; up; shot d1-sync
$adb shell cmd uimode night yes; sleep 3
size 904x2316 420
open 14; shot e1-cover-week; tap "your targets" || true; shot e2-cover-sheet
$adb shell cmd uimode night no; sleep 3
size 1752x2800 340
open 14; shot f1-tab-week
$adb logcat -d | grep -E "RasoiSeed|Health Connect|HealthConnect.*(Exception|denied)" | grep -i rasoi | head -20 || true
$adb logcat -d -s AndroidRuntime:E > screens/crashes.txt || true
cat screens/crashes.txt
$adb shell pidof app.rasoi

# Small copies go into this run's log, so they can be read wherever the log can.
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
