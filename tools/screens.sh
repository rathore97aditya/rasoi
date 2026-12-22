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
# Taps the first thing whose spoken label starts with the given words.
tap() {
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null
    set -- $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -m1 "content-desc=\"$1" \
        | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    sleep 6
}
# Taps the first thing whose visible text starts with the given words.
tapText() {
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null
    set -- $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -m1 " text=\"$1" \
        | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    sleep 6
}
open() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/.MainActivity; sleep "${1:-12}"; }

$adb shell wm size 1080x2340
$adb shell wm density 440
open 30
$adb shell input keyevent BACK; sleep 2
# The Week view opens on the next meal. The phone's clock is moved to see each time of day.
$adb root; $adb wait-for-device; sleep 5
$adb shell settings put global auto_time 0
day=$(date -u +%m%d); year=$(date -u +%Y)
at() {
    $adb shell am force-stop app.rasoi
    $adb shell date "${day}$1${year}" > /dev/null
    open 10
    shot "week-$2"
}
has() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null; $adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -c "content-desc=\"$1" || true; }
at() { $adb shell am force-stop app.rasoi; $adb shell date "${day}$1${year}" > /dev/null; open 10; }
at 1300
shot u-0-before
echo "STATE before: rice=$(has 'remove Jeera rice') undo=$(has undo)"
tap "remove Jeera rice"
shot u-1-removed
echo "STATE removed: rice=$(has 'remove Jeera rice')"
at 1300
tap "remove Curd" 
$adb shell uiautomator dump /sdcard/ui.xml > /dev/null
echo "STATE bar: $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -c 'content-desc="undo"' || true)"
at 1300
# Press Undo straight after removing, by where the bar is, so that the slow dump does not outlast it.
$adb shell uiautomator dump /sdcard/ui.xml > /dev/null
bounds() { $adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -m1 "content-desc=\"$1" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*'; }
set -- $(bounds "remove Dal tadka")
$adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
sleep 3
shot u-2-bar
$adb shell input tap 940 1980
sleep 4
shot u-3-after-undo
echo "STATE after undo: dal=$(has 'remove Dal tadka')"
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
