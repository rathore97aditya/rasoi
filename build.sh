#!/bin/sh
# Builds the APK with Ubuntu's Android tools (no Android Studio, no Gradle).
#   sudo apt-get install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-21-jdk-headless
# On a Mac, use Android Studio with the Gradle files instead.
set -eu
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
OUT=build/manual
rm -rf "$OUT" && mkdir -p "$OUT/classes"
# A hand build leaves updateRepo empty, which turns the update check off.
sed -e 's|<manifest |<manifest package="app.rasoi" |' -e "s|\${updateRepo}|${UPDATE_REPO:-}|" \
    -e '/dataExtractionRules/d' -e '/foregroundServiceType/s| *android:foregroundServiceType="shortService" */>| />|' \
    app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"
# The old Android tools here do not know the Android 12 settings; the Gradle build does.
cp -r app/src/main/res "$OUT/res" && rm -rf "$OUT"/res/values*-v31 "$OUT"/res/xml-v31
aapt2 compile --dir "$OUT/res" -o "$OUT/res.zip"
aapt2 link -I "$JAR" --manifest "$OUT/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 34 \
    --version-code 5 --version-name 0.5 --debug-mode --custom-package app.rasoi --java "$OUT/gen" \
    -A app/src/main/assets -o "$OUT/unaligned.apk" "$OUT/res.zip"
# The two libraries are only downloaded by the Gradle build, so a hand build uses stand-ins.
mkdir -p "$OUT/stub" && cp tools/PhoneReader.java.stub "$OUT/stub/PhoneReader.java"
cp tools/PdfText.java.stub "$OUT/stub/PdfText.java"
cp tools/SignInService.java.stub "$OUT/stub/SignInService.java"
cp tools/Newer.java.stub "$OUT/stub/Newer.java"
cp tools/HealthReader.java.stub "$OUT/stub/HealthReader.java"
cp tools/WatchLink.java.stub "$OUT/stub/WatchLink.java"
# Java 8 syntax only, and no lambdas: dalvik-exchange cannot turn them into Android code.
javac -source 8 -target 8 -encoding UTF-8 -nowarn -bootclasspath "$JAR" -d "$OUT/classes" \
    $(find app/src/main/java -name '*.java' ! -name PhoneReader.java ! -name PdfText.java ! -name SignInService.java ! -name Newer.java ! -name HealthReader.java ! -name WatchLink.java ! -name WatchService.java) \
    "$OUT/stub/PhoneReader.java" "$OUT/stub/PdfText.java" "$OUT/stub/SignInService.java" "$OUT/stub/Newer.java" "$OUT/stub/HealthReader.java" "$OUT/stub/WatchLink.java" "$OUT/gen/app/rasoi/R.java"
if javap -c -p $(find "$OUT/classes" -name '*.class') | grep -q invokedynamic; then
    echo "A lambda or method reference slipped in; use an anonymous class." >&2; exit 1
fi
dalvik-exchange --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && zip -q unaligned.apk classes.dex)
zipalign -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
[ -f app/debug.keystore ] || keytool -genkeypair -keystore app/debug.keystore -storepass android \
    -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Rasoi Debug"
apksigner sign --ks app/debug.keystore --ks-pass pass:android --out build/rasoi-debug.apk "$OUT/aligned.apk"
apksigner verify --verbose build/rasoi-debug.apk
ls -l build/rasoi-debug.apk
