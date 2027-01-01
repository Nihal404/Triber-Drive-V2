#!/usr/bin/env bash
# Requires an installed Android SDK, OpenJDK 17+, Python 3 and curl.
set -eu
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}"
B="$SDK/build-tools/${ANDROID_BUILD_TOOLS:-35.0.0}"
J="$SDK/platforms/android-35/android.jar"
python3 fetch.py
mkdir -p out/classes/com/android/tools out/gen
sed -e 's|<manifest |<manifest package="com.nihal.triberdrive.launcher" |' -e 's|android:name="\.|android:name="com.nihal.triberdrive.|g' ../../app/src/main/AndroidManifest.xml > out/AndroidManifest.xml
"$B/aapt2" compile --dir ../../app/src/main/res -o out/resources.zip
"$B/aapt2" link -o out/res.apk -I "$J" --manifest out/AndroidManifest.xml --java out/gen --custom-package com.nihal.triberdrive --version-name 2.4.1 --version-code 13 --min-sdk-version 23 --target-sdk-version 34 -0 mp4 -0 mp3 out/resources.zip
javac -source 8 -target 8 -bootclasspath "$J:$B/core-lambda-stubs.jar" -d out/classes $(find out/gen ../../app/src/main/java -name '*.java')
echo "android_merged_manifest=$PWD/out/AndroidManifest.xml
android_resource_apk=$PWD/out/res.apk
android_custom_package=com.nihal.triberdrive.launcher" > out/classes/com/android/tools/test_config.properties
CP="out/classes:$(echo libs/*.jar|tr ' ' ':')"
javac -proc:none -cp "$CP:$J" -d out/classes Smoke.java Player.java
for suite in Smoke Player; do
    java --add-opens=java.base/java.io=ALL-UNNAMED -Drobolectric.offline=true -Drobolectric.dependency.dir="$PWD" -cp "$CP:$(ls android-all-instrumented-15*.jar |head -1)" org.junit.runner.JUnitCore "$suite"
done
