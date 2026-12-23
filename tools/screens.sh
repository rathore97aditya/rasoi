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
    local found=""
    for try in 1 2 3 4; do
        $adb shell rm -f /sdcard/ui.xml
        $adb shell uiautomator dump /sdcard/ui.xml > /dev/null || true
        found=$($adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -m1 " text=\"$1" \
            | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*' | tr '\n' ' ') && break
        sleep 2
    done
    set -- $found
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    sleep 6
}
open() { $adb shell am force-stop app.rasoi; $adb shell am start -W -n app.rasoi/.MainActivity; sleep "${1:-12}"; }


$adb root > /dev/null; sleep 4; $adb wait-for-device
$adb shell wm size 1080x2340
$adb shell wm density 440
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><boolean name=\"soakAsked\" value=\"true\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
# What can be read on screen, for the log.
texts() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    echo "on screen $1: $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -o ' text="[^"]*[^"]"' | sed 's/ text=//' | head -30 | tr '\n' ' ')"; }
recipes() { open 20; tapText "Recipes" || tapText "Recipes" || true; sleep 14; }
open 20; sleep 8; shot w1-week
recipes; shot r1-phone
tap "nutrition, about" || true
texts dialog; shot r2-dialog
tapText "OK\"" || true
tapText "Besan chilla\"" || true
sleep 6; shot r3-sheet
$adb shell input swipe 540 1900 540 900 500; sleep 3; shot r3-sheet-grid
$adb shell wm size 904x2316; $adb shell wm density 420; sleep 15
open 20; sleep 6; shot w4-week-cover
recipes; shot r4-fold-cover
tapText "Besan chilla\"" || true
sleep 6; $adb shell input swipe 450 1800 450 900 500; sleep 3; shot r4-cover-grid
$adb shell cmd uimode night yes; sleep 8; recipes; shot r5-dark
$adb shell cmd uimode night no
$adb shell wm size 1812x2176; $adb shell wm density 420; sleep 15
open 20; sleep 6; shot w5-week-inner
$adb shell wm size 2800x1752; $adb shell wm density 340; sleep 15; recipes; shot r6-tablet
$adb logcat -d | grep -E "AndroidRuntime" | grep -E "E |FATAL" | head -20 || true
$adb logcat -d -s AndroidRuntime:E > screens/crashes.txt || true
cat screens/crashes.txt
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
