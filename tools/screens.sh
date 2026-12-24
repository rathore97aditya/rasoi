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


printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><boolean name=\"soakAsked\" value=\"true\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
texts() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    echo "on screen $1: $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -o ' text="[^"]*[^"]"' | sed 's/ text=//' | head -60 | tr '\n' ' ')"; }
size() { $adb shell wm size $1; $adb shell wm density $2; }
sheet() { open 14; tap "Recipes" || tap "Recipes" || true; sleep 6; tap "open $1" || true; sleep 4; }
size 1080x2340 450
open 45
sheet "Aglio olio"; sleep 25; shot p1-ingredients; texts p1
tap "Method tab" && shot p2-method || true
$adb shell input swipe 540 1700 540 700 400; sleep 3; shot p3-method-end
tap "rate 4 of 5" && shot p4-rated && texts p4 || true
$adb shell input swipe 540 700 540 2000 300; sleep 3
tap "Nutrition tab" && shot p5-nutrition || true
tap "photo credit" && shot p6-credit && tapText "OK" || true
tap "Easy " && shot p7-easy && tapText "OK" || true
tap "change cooking time" && shot p8-time && tapText "Cancel" || true
tap "close" || true
tap "open Aam panna" && shot p9-bare && tap "Method tab" && shot p10-no-method || true
tap "close" || true
$adb shell settings put system font_scale 1.3
size 904x2316 420
sheet "Aglio olio"; shot c1-bigfont
$adb shell settings put system font_scale 1.0
sheet "Aglio olio"; shot c2-cover
tap "Nutrition tab" && shot c3-cover-nutrition || true
size 1812x2176 420
sheet "Aglio olio"; shot u1-open
$adb shell cmd uimode night yes; sleep 3
sheet "Aglio olio"; shot u2-open-dark
size 1080x2340 450
sheet "Aglio olio"; shot p11-dark
$adb shell cmd uimode night no; sleep 3
size 1752x2800 340
sheet "Aglio olio"; shot t1-upright
size 2800x1752 340
sheet "Aglio olio"; shot t2-sideways
# The tour's two steps that sit on a recipe.
size 1080x2340 450
open 14
tap "tour of the app" && tapText "Full tour" || true
for n in $(seq 1 14); do
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    if $adb shell cat /sdcard/ui.xml | grep -q 'text="Videos"'; then shot tour-videos; fi
    if $adb shell cat /sdcard/ui.xml | grep -q 'text="More for a recipe"'; then shot tour-more; break; fi
    tap "tour next" || true
done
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
