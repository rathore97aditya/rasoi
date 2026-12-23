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
    # The dump now and then comes back empty on a busy emulator, so look up to four times.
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
node test/mock-zepto.js > /tmp/mock.log 2>&1 &
$adb reverse tcp:8766 tcp:8766
# Skip the browser's first-run screens.
$adb shell 'echo "chrome --disable-fre --no-default-browser-check --no-first-run" > /data/local/tmp/chrome-command-line'
$adb shell am set-debug-app --persistent com.android.chrome
open 30
tapText "NOT NOW" || true
tap "Grocery" && tap "show at home" || true
tap "Add items" && shot z1-add-sheet || true
tapText "Zepto orders" && shot z2-connect || true
tapText "SIGN IN" || tapText "Sign in" || true
sleep 15; shot z3-browser
tapText "No thanks" || true
tapText "Use without" || true
# Long enough for Android to put the waiting app to sleep, as typing an OTP would.
sleep 45
shot z3b-browser-later
tapText "Finish signing in" || tap "Finish signing in" || true
sleep 10; shot z4-signed-in
$adb shell dumpsys activity services app.rasoi | grep -E "SignInService|isForeground" | head -5 || true
tapText "Back to Rasoi" || tap "Back to Rasoi" || true
sleep 10; shot z5-orders
# Also what a person would do if the page were still loading: switch back.
$adb shell am start -n app.rasoi/.MainActivity; sleep 8; shot z5b-switched-back
tapText "20 Dec" && shot z6-review || true
tapText "ADD" && shot z7-added || true
tapText "OK" || true
shot z8-at-home
tap "Sync" && shot z9-sync || true
tapText "Zepto" && shot z10-orders-again || true
curl -s http://127.0.0.1:8766/called || true
$adb shell run-as app.rasoi grep -c zreport files/rasoi.json || true
$adb logcat -d | grep -E "Rasoi|AndroidRuntime" | tail -30 || true
$adb logcat -d -s AndroidRuntime:E > screens/crashes.txt || true
cat screens/crashes.txt
set +x
for f in screens/*.png; do
    java -Djava.awt.headless=true tools/Shrink.java "$f"
    echo "=== picture $(basename "${f%.png}.jpg")"
    base64 -w 2000 "${f%.png}.jpg" | sed 's/^/b64 /'
done
echo "=== end of pictures"
