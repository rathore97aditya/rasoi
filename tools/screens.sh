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


$adb shell wm size 1080x2340
$adb shell wm density 440
open 30
tapText "NOT NOW" || true
$adb shell mkdir -p /sdcard/Pictures
for f in bill order; do
    $adb push tools/fixtures/$f.png /sdcard/Pictures/$f.png
    $adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/$f.png > /dev/null
done
sleep 10
$adb shell content query --uri content://media/external/images/media --projection _id:_display_name | tr -d '\r' > /tmp/media.txt
cat /tmp/media.txt
send() {
    id=$(grep "_display_name=$1.png" /tmp/media.txt | sed 's/.*_id=\([0-9]*\).*/\1/' | head -1)
    $adb shell am force-stop app.rasoi
    $adb shell am start -W -n app.rasoi/.MainActivity
    sleep 12
    $adb shell am start -n app.rasoi/.MainActivity -a android.intent.action.SEND -t image/png \
        -d content://media/external/images/media/$id --eu android.intent.extra.STREAM content://media/external/images/media/$id --grant-read-uri-permission
    sleep 25
}
start=$(date +%s); send bill
# The first read on a software-only phone is slow; wait until the check list is up.
for n in 1 2 3 4 5 6 7 8 9 10 11 12; do
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    $adb shell cat /sdcard/ui.xml | grep -q 'text="CANCEL"' && $adb shell cat /sdcard/ui.xml | grep -q 'text="ADD"' && break
    sleep 8
done
echo "bill read after $(($(date +%s) - start)) s"
shot b1-bill
$adb shell input swipe 540 1500 540 700 400; sleep 3; shot b2-bill-more
tapText "CANCEL" || true
send order
for n in 1 2 3 4 5 6 7 8 9 10 11 12; do
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    $adb shell cat /sdcard/ui.xml | grep -q 'text="ADD"' && break
    sleep 8
done
shot b3-order
tapText "ADD" && shot b4-added || true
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
