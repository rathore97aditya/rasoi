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
PAGE=1 node test/mock-zepto.js > /tmp/mock.log 2>&1 &
$adb reverse tcp:8766 tcp:8766
$adb shell 'echo "chrome --disable-fre --no-default-browser-check --no-first-run" > /data/local/tmp/chrome-command-line'
$adb shell am set-debug-app --persistent com.android.chrome
open 40
tapText "NOT NOW" || true
tap "Grocery" || tapText "Grocery" || true
shot p1-to-buy
tapText "Zepto prices" || tapText "ZEPTO PRICES" || true
shot p2-connect
tapText "SIGN IN" || tapText "Sign in" || true
sleep 15
tapText "No thanks" || true
tapText "Use without" || true
shot p3-browser
tapText "Finish signing in" || tap "Finish signing in" || true
sleep 10
tapText "Back to Rasoi" || tap "Back to Rasoi" || true
sleep 8
shot p4-back
$adb shell am start -n app.rasoi/.MainActivity; sleep 6
tapText "CLOSE" || tapText "Close" || true
tapText "NOT NOW" || tapText "Not now" || true
tapText "Grocery" || tap "Grocery" || true
tapText "Zepto prices" || tapText "ZEPTO PRICES" || true
shot p5-address
tapText "Home" || true
sleep 10
shot p6-prices
tapText "Zepto ₹" || true
shot p7-choices
$adb shell input keyevent BACK; sleep 2
$adb shell input swipe 540 1800 540 700 300; sleep 3
shot p8-further-down
curl -s http://127.0.0.1:8766/called || true
$adb logcat -d -s AndroidRuntime:E > screens/crashes.txt || true
cat screens/crashes.txt
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
