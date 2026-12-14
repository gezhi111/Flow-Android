#!/bin/bash
set -eu
B="${BT:-../android-15}"
A="${ANDROID_JAR:-../android-35/android.jar}"
mkdir -p out/instrument
"$B/aapt2" link -I "$A" --manifest tests/device/AndroidManifest.xml -o out/check.apk
java -jar "${ECJ:-.deps/ecj.jar}" -proc:none -source 1.8 -target 1.8 -bootclasspath "$A:$B/core-lambda-stubs.jar" -cp out/classes:yaml.jar:hev.jar -d out/instrument tests/device/Smoke.java
"$B/d8" --min-api 34 --lib "$A" --classpath out/classes --output out/instrument out/instrument/cn/flow/app/Smoke.class
zip -jq out/check.apk out/instrument/classes.dex
"$B/apksigner" sign --ks "${KEYSTORE:-../test.p12}" --ks-pass "file:${PASSWORD_FILE:-../pass}" --out out/suite.apk out/check.apk
