#!/usr/bin/env bash
# Fetch and verify the exact binaries used by the Android app. No private credentials required.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .deps lib/arm64-v8a
tmp=$(mktemp -d .deps/flow.XXXXXXXX)
trap 'rm -rf "$tmp"' EXIT
get() {
  local name=$1 sha=$2 url=$3
  curl -fLsS --retry 3 --proto '=https' --proto-redir '=https' "$url" -o "$tmp/$name"
  echo "$sha  $tmp/$name" | sha256sum -c -
}
core=https://github.com/MetaCubeX/mihomo/releases/download/v1.19.34
maven=https://repo.maven.apache.org/maven2
get ecj.jar 01f5a92ac19bb2b3bf85e295a68f2c73c264369109158b566ce9b490af982948 "$maven/org/eclipse/jdt/ecj/3.39.0/ecj-3.39.0.jar"
get yaml.jar 63a76fe66b652360bd4c2c107e6f0258daa7d4bb492008ba8c26fcd230ff9146 "$maven/org/yaml/snakeyaml/2.3/snakeyaml-2.3.jar"
get tunnel.aar 1bbdf035cf1185bcff63a3c8396b4949cff8cf385023d3f4d16dff786902ad34 https://github.com/heiher/hev-socks5-tunnel/releases/download/2.21.0/hev-socks5-tunnel.aar
get android.gz 48a71fc6a68e2909587176e0ab7185d8f2fac298fa96ccdacf30ea86ab2359b5 "$core/mihomo-android-arm64-v8-v1.19.34.gz"
gzip -dc "$tmp/android.gz" > "$tmp/libmihomo.so"
unzip -p "$tmp/tunnel.aar" jni/arm64-v8a/libhev-socks5-tunnel.so > "$tmp/libhev-socks5-tunnel.so"
unzip -p "$tmp/tunnel.aar" classes.jar > "$tmp/hev.jar"
mv "$tmp/"*.so lib/arm64-v8a/
mv "$tmp/hev.jar" "$tmp/yaml.jar" .
mv "$tmp/ecj.jar" .deps/
sha256sum -c SHA256SUMS
if [[ ${1:-} == --tests ]]; then
  get linux.gz 2763f5b414527f7baf6dc57e3f82f3ab561eedf34bfd7c2f2cde1f7e592efe06 "$core/mihomo-linux-amd64-compatible-v1.19.34.gz"
  get json.jar 3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed "$maven/org/json/json/20240303/json-20240303.jar"
  gzip -dc "$tmp/linux.gz" > "$tmp/mih"
  chmod +x "$tmp/mih"
  mv "$tmp/json.jar" "$tmp/mih" .deps/
fi
