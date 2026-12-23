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
# Reminder time: three minutes from now on the virtual phone's own clock.
now=$($adb shell date +%H:%M | tr -d '\r')
at=$(( 10#${now%:*} * 60 + 10#${now#*:} + 4 ))
printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><boolean name=\"tourOffered\" value=\"true\" /><int name=\"soakAt\" value=\"$at\" /></map>" > /tmp/me.xml
$adb push /tmp/me.xml /data/local/tmp/me.xml
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/me.xml shared_prefs/rasoi.xml
open 20
shot s1-why
tapText "CONTINUE" || true
shot s2-android-asks
tapText "Allow\"" || true
shot s3-week
open 12
tap "Sync" || tapText "Sync" || true
shot s4-settings
$adb shell input keyevent KEYCODE_HOME
echo "alarm before:"; $adb shell dumpsys alarm | grep -A3 "app.rasoi" | head -12 || true
# The real alarm, not a test button.
for n in $(seq 1 24); do
    $adb shell dumpsys notification --noredact | grep -q "android.title=String (Soak" && break
    sleep 15
done
echo "notification after wait $n at $($adb shell date +%H:%M)"
$adb shell dumpsys notification --noredact | grep -E "android.title=|android.text=" | head -6 || true
$adb shell cmd statusbar expand-notifications; sleep 4; shot s5-notification
$adb shell cmd statusbar collapse; sleep 2
echo "alarm after:"; $adb shell dumpsys alarm | grep -A3 "app.rasoi" | head -12 || true
# A restart forgets alarms; the app must set its own again without being opened.
$adb reboot; sleep 10; timeout 240 $adb wait-for-device
timeout 240 bash -c "until [ \"\$($adb shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 3; done"
sleep 45
$adb root > /dev/null; sleep 4; $adb wait-for-device
echo "alarm after restart:"; $adb shell dumpsys alarm | grep -A3 "app.rasoi" | head -12 || true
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
