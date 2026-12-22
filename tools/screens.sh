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
open 45
shot 0-offer
# The opening animation, slowed down ten times so that it can be pictured.
$adb shell settings put global animator_duration_scale 10
splash() {
    $adb shell am force-stop app.rasoi
    $adb shell am start -n app.rasoi/.MainActivity
    for t in a b c d e f; do sleep 3; shot "$1-$t"; done
    sleep 10
    shot "$1-after"
}
splash opening
# A tap part of the way through goes straight to the app.
$adb shell am force-stop app.rasoi
$adb shell am start -n app.rasoi/.MainActivity
sleep 9
shot opening-before-tap
$adb shell input tap 540 1200
sleep 2
shot opening-tapped
$adb shell cmd uimode night yes; sleep 3
splash opening-dark
$adb shell cmd uimode night no; sleep 3
$adb shell settings put global animator_duration_scale 1
open 15
shot 1-week
tap "add a side to" && shot 6-side-picker && $adb shell input keyevent BACK && sleep 2 || true
tap "add to" && shot 7-add-picker && $adb shell input keyevent BACK && sleep 2 || true
# Who eats a meal, and each one's portion of a dish.
tap "who eats" && shot 17-who-eats && tap "Ravi Light" && shot 17b-light && tapText "Done" && shot 17c-week-light || true
tapText "Dal tadka" && shot 18-dish-menu || true
$adb shell input keyevent BACK; sleep 2
$adb shell input swipe 540 1600 540 900 500; sleep 3
tapText "Roti" && tapText "Portions" && shot 19-portions-roti && tap "Asha more" && shot 20-roti-changed \
    && tapText "Done" && shot 21-week-after || true
tapText "Paneer bhurji" && tapText "Portions" && shot 22-portions-katori && tapText "Done" || true
$adb shell input swipe 540 600 540 2000 300; sleep 3
tapText "Poha" && tapText "Portions" && shot 23-portions-rough && tapText "Done" || true
$adb shell input swipe 540 600 540 2000 300; sleep 3
# Recipes: the list, one dish opened, and its menu.
tap "Recipes" && shot 8-recipes || true
tap "open " && shot 8b-recipe-sheet && tap "more options" && shot 8c-recipe-menu || true
$adb shell input keyevent BACK; sleep 2
tap "close" || true
# Grocery: tick the first two things to buy, look At home, unfold what was ticked, send one back.
tap "Grocery" && shot 9-grocery || true
tap "mark " && tap "mark " && shot 10-ticked && tap "show at home" && shot 11-at-home || true
tap "ticked off" && shot 12-ticked-list && tap "untick " && shot 13-after-undo || true
# The add sheet, and a typed list with amounts.
tap "Add items" && shot 14-add-sheet && tapText "Search, or type" \
    && $adb shell input text '2%skg%sbesan,1%skg%srajma' && sleep 4 && shot 14b-typed-list \
    && tapText "Add 2 kg" && shot 14c-review && tapText "ADD" && shot 14d-added && tapText "OK" || true
tap "show to buy" || true
tap "Sync" && shot 15-sync-new || true
tap "Week" || true
$adb shell input swipe 540 1800 540 500 600; sleep 4
shot 2-week-scrolled
$adb shell input swipe 540 1900 540 200 300; sleep 1
$adb shell input swipe 540 1900 540 200 300; sleep 4
shot 3-week-bottom
$adb shell cmd uimode night yes; sleep 3
open
shot 4-week-dark
$adb shell cmd uimode night no; sleep 3
$adb shell wm size 1856x2160
$adb shell wm density 420
open
shot 5-week-unfolded

printf '%s' "<?xml version='1.0' encoding='utf-8'?><map><string name=\"me\">person:1</string><string name=\"url\">https://example.invalid/exec</string><string name=\"key\">made-up-key</string></map>" > /tmp/prefs.xml
$adb push /tmp/prefs.xml /data/local/tmp/prefs.xml
$adb shell am force-stop app.rasoi
$adb shell run-as app.rasoi mkdir -p shared_prefs
$adb shell run-as app.rasoi cp /data/local/tmp/prefs.xml shared_prefs/rasoi.xml
$adb shell wm size 1080x2340
$adb shell wm density 440
open
tap "Sync" && shot 16-sync-set-up || true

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
at 0900 morning
tap "mark Poha" || true
# Away and back again: breakfast is ticked, so lunch is next.
$adb shell input keyevent HOME; sleep 3
$adb shell am start -W -n app.rasoi/.MainActivity; sleep 4
shot week-back-after-tick
at 1300 noon
tap "show Breakfast" && shot week-noon-unfolded || true
tap "fold away Tue breakfast" || tap "fold away $(date -u +%a) breakfast" || true
shot week-noon-folded
at 1800 evening
at 2330 night
at 1800 evening-again
$adb shell cmd uimode night yes; sleep 3
open 10
shot week-evening-dark
$adb shell cmd uimode night no; sleep 3

# Removing a dish or a whole meal, with Undo, and adding a snack.
quick() {
    $adb shell uiautomator dump /sdcard/ui.xml > /dev/null
    set -- $($adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -m1 "content-desc=\"$1" \
        | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*')
    [ $# -eq 4 ] && $adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    sleep 1
}
dow=$(date -u +%a)
at 1300 before-delete
quick "remove Jeera rice" && shot del-1-dish || true
quick "undo" && sleep 3 && shot del-2-undone || true
quick "remove $dow lunch" && shot del-3-meal || true
sleep 9
shot del-4-bar-gone
tap "Grocery" && shot del-5-grocery || true
tap "Week" || true
tap "add $dow snack" && shot snack-1-picker || true
tapText "+ Salad" && shot snack-2-added || true
tap "add to $dow snack" && tapText "Type it" && $adb shell input text 'Chai' && tapText "ADD" && shot snack-3-typed || true
tap "fold away $dow snack" && shot snack-4-folded || true
$adb shell cmd uimode night yes; sleep 3
open 10
shot snack-5-dark
$adb shell cmd uimode night no; sleep 3

# A tablet the size of a Galaxy Tab S7+, held both ways.
tablet() {
    $adb shell wm size $1
    $adb shell wm density 340
    open 14
    shot "tab-$2-week"
    tap "Grocery" && shot "tab-$2-grocery" || true
    tap "show at home" && shot "tab-$2-athome" || true
    tap "Recipes" && shot "tab-$2-recipes" || true
    tap "open " && shot "tab-$2-recipe-sheet" || true
    $adb shell input keyevent BACK; sleep 2
    tap "Sync" && shot "tab-$2-sync" || true
    tapText "Who eats" && shot "tab-$2-whose" || true
    $adb shell input keyevent BACK; sleep 2
    tap "Week" || true
    tap "tour of the app" && tapText "Full tour" && shot "tab-$2-tour-1" || true
    tap "tour next" && shot "tab-$2-tour-2" || true
    tap "tour end" || true
}
tablet 1752x2800 upright
tablet 2800x1752 sideways

# The whole tour, a picture of every step, pressing what each hands-on step asks for. Your saved
# data must come out of it unchanged.
$adb shell wm size 1080x2340
$adb shell wm density 440
open
before=$($adb shell run-as app.rasoi md5sum files/rasoi.json)
$adb logcat -c
tap "tour of the app" && tapText "Full tour" || true
shows() { $adb shell uiautomator dump /sdcard/ui.xml > /dev/null; $adb shell cat /sdcard/ui.xml | grep -q "content-desc=\"$1"; }
for n in $(seq 1 25); do
    name=tour-$(printf %02d $n)
    shot "$name"
    line=$($adb logcat -d -s RasoiTour:D | grep "step $n press" | tail -1 || true)
    if [ -n "$line" ]; then
        set -- $(echo "$line" | sed 's/.* press \([0-9]*\) \([0-9]*\) goes=\(.*\)/\1 \2 \3/' | tr -d '\r')
        $adb shell input tap "$1" "$2"
        sleep 6
        shot "$name-pressed"
        # Some presses lead straight on to the next step.
        [ "$3" = true ] && continue
        # Close whatever the press opened, such as a list of days.
        shows "tour next" || { $adb shell input keyevent BACK; sleep 3; shot "$name-closed"; }
    fi
    tap "tour next" || true
done
shot tour-after
echo "hands-on presses that registered:"
$adb logcat -d -s RasoiTour:D | grep -c " done" || true
$adb logcat -d -s RasoiTour:D | grep " done" || true

# Skip section: from the first step, five skips reach the end.
tap "tour of the app" && tapText "Full tour" || true
for n in 1 2 3 4 5; do
    tap "tour skip section" || true
    shot "skip-$n"
done
after=$($adb shell run-as app.rasoi md5sum files/rasoi.json)
echo "data before: $before"
echo "data after:  $after"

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
