#!/usr/bin/env bash
# Run after bootstrap.sh --tests. Keep every generated file away from release outputs.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
export BT="${BT:-${ANDROID_HOME:?Set ANDROID_HOME or BT}/build-tools/35.0.0}"
export ANDROID_JAR="${ANDROID_JAR:-${ANDROID_HOME:?Set ANDROID_HOME or ANDROID_JAR}/platforms/android-35/android.jar}"
BT=$(realpath -e "$BT")
ANDROID_JAR=$(realpath -e "$ANDROID_JAR")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/.deps"
cp -R AndroidManifest.xml SHA256SUMS build.sh src tests res assets lib hev.jar yaml.jar "$work/"
cp .deps/{ecj.jar,json.jar,mih} "$work/.deps/"
cd "$work"
export ECJ="$work/.deps/ecj.jar"
sha256sum -c SHA256SUMS
python3 tests/test_verify_apk.py
bash tests/regression.sh

export KEYSTORE="$work/check.p12" PASSWORD_FILE="$work/check.pass"
openssl rand -hex 24 > "$PASSWORD_FILE"
keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -storepass:file "$PASSWORD_FILE" \
  -alias flow -keyalg RSA -keysize 2048 -validity 2 -dname CN=FlowCI
bash build.sh
"$BT/zipalign" -c 4 Flow.apk
python3 tests/verify_apk.py Flow.apk
