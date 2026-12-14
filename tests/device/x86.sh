#!/bin/bash
# Run in project root, alongside the same SDK used for ARM64.
set -eu
mkdir -p out/emulator/lib/x86_64
cp -r src tests res assets build.sh *.jar AndroidManifest.xml out/emulator/
cd out/emulator
curl -fsSL https://github.com/MetaCubeX/mihomo/releases/download/v1.19.34/mihomo-android-amd64-v1.19.34.gz -o amd.gz
echo '99ce9a0226e12c718e749436d7ae0f35300b6e19f757edd09994efd1eab5d2ff  amd.gz' | sha256sum -c -
gzip -dc amd.gz >lib/x86_64/libmihomo.so
curl -fsSL https://github.com/heiher/hev-socks5-tunnel/releases/download/2.21.0/hev-socks5-tunnel.aar -o tunnel.aar
echo '1bbdf035cf1185bcff63a3c8396b4949cff8cf385023d3f4d16dff786902ad34  tunnel.aar' | sha256sum -c -
unzip -p tunnel.aar jni/x86_64/libhev-socks5-tunnel.so >lib/x86_64/libhev-socks5-tunnel.so
sed -i s/arm64-v8a/x86_64/ build.sh
bash build.sh
bash tests/device/build.sh
