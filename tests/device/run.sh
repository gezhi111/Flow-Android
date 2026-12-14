#!/bin/bash
# Disposable Android 14 emulator only. No user credentials or real profiles.
set -eu
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = "1" ] || { echo 'Use a disposable emulator';exit 1; }
adb install -r Flow.apk
adb install -r out/suite.apk
adb shell appops set cn.flow.app ACTIVATE_VPN allow
adb shell am instrument -w cn.flow.suite/cn.flow.app.Smoke
adb logcat -d -s FlowCheck
