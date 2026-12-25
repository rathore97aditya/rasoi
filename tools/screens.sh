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
tapText() { find_tap " text=\"$1"; local r=$?; sleep 3; return $r; }
size() { $adb shell wm size $1; $adb shell wm density $2; }
open() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/.MainActivity; sleep "${1:-10}"; tapText "Later\"" || true; }
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><boolean name=\"soakAsked\" value=\"true\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
# As on a phone that asked Wikipedia before these two had a picture.
now=$(date +%s)000
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><long name=\"none:aloo-pyaaz-lachha-paratha\" value=\"$now\" /><long name=\"none:appe\" value=\"$now\" /></map>" > /tmp/photos.xml
$adb push /tmp/photos.xml /data/local/tmp/photos.xml
$adb shell run-as app.rasoi cp /data/local/tmp/photos.xml shared_prefs/photos.xml
size 1080x2340 420
open 45
tap "Recipes" || true; sleep 25; shot p1-grid
$adb shell input swipe 540 1700 540 700 600; sleep 12; shot p2-grid-more
$adb shell input swipe 540 700 540 1900 300; sleep 2
for d in "Aloo gobi" "Aglio olio" "Aloo pyaaz lachha paratha"; do
    tap "open $d" || true; sleep 8; shot "s-${d// /_}"; tap "close" || true
done
for d in biryani baingan; do
    open 10; tap "Recipes" || true; sleep 4
    tapText "Search dishes" || true; $adb shell input text $d; sleep 2; $adb shell input keyevent BACK; sleep 8
    shot "q-$d"
    tap "open " || true; sleep 8; shot "s-$d"; tap "close" || true
done
open 10; tap "add to" || true; sleep 15; shot w1-picker; $adb shell input keyevent BACK; sleep 2
for spec in "cover 904x2316 420" "open 1812x2176 420" "tab 1752x2800 340" "tabwide 2800x1752 340"; do
    set -- $spec
    size $2 $3; open 10; tap "Recipes" || true; sleep 25; shot $1-grid
    tap "open Aloo gobi" || true; sleep 8; shot $1-sheet; tap "close" || true
done
size 1080x2340 420
$adb shell cmd uimode night yes; sleep 3
open 10; tap "Recipes" || true; sleep 10; shot d-grid; tap "open Aloo gobi" || true; sleep 6; shot d-sheet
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
