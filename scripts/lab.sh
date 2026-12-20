#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_SERIAL:?select synthetic emulator only}"
[[ "$ANDROID_SERIAL" == emulator-* ]]
[[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]]
id=dev.bidik.camera.debug
dir=${1:-lab-results}
mkdir -p "$dir"
adb shell 'grep -m1 KernelPageSize /proc/self/smaps' >"$dir/page.txt"
adb shell am start -W -n "$id/dev.bidik.camera.MainActivity" >"$dir/start.txt"
sleep 3
adb exec-out screencap -p >"$dir/initial.png"
adb shell dumpsys meminfo "$id" >"$dir/memory.txt"
adb shell dumpsys gfxinfo "$id" framestats >"$dir/frames.txt"
adb shell dumpsys thermalservice >"$dir/thermal.txt"
