#!/bin/bash
set -eu
cd "$(dirname "$0")"
B="${BT:-../android-15}"
A="${ANDROID_JAR:-../android-35/android.jar}"
rm -rf out/classes
mkdir -p out/classes
"$B/aapt2" compile --dir res -o out/res.zip
"$B/aapt2" link -I "$A" --manifest AndroidManifest.xml -A assets -o out/base.apk out/res.zip
java -jar "${ECJ:-.deps/ecj.jar}" -proc:none -source 1.8 -target 1.8 -bootclasspath "$A:$B/core-lambda-stubs.jar" -cp yaml.jar:hev.jar -d out/classes $(find src -name '*.java')
"$B/d8" --min-api 34 --lib "$A" --output out yaml.jar hev.jar $(find out/classes -name '*.class')
zip -q out/base.apk lib/arm64-v8a/*.so
zip -jq out/base.apk out/classes.dex
"$B/zipalign" -f 4 out/base.apk out/aligned.apk
"$B/apksigner" sign --ks "${KEYSTORE:-../test.p12}" --ks-pass "file:${PASSWORD_FILE:-../pass}" --out Flow.apk out/aligned.apk
"$B/apksigner" verify --verbose Flow.apk
