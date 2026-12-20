#!/usr/bin/env bash
# Run only with the owner's consent and a public calibration target.
set -euo pipefail
cd "$(dirname "$0")/.."
install=0 instrument=0 consent=0 serial=${ANDROID_SERIAL:-} seconds=60
variant=qa
flags=()
while (($#)); do
 case "$1" in
  --authorized) consent=1;;
  --serial) serial=$2; shift;;
  --install) install=1;;
  --instrument) instrument=1;;
  --research) variant=research;;
  --seconds) seconds=$2; shift;;
  --manual|--chart|--capture) flags+=("$1");;
  *) echo "Usage: $0 --authorized [--serial ID] [--install] [--instrument] [--research] [--seconds N] [--manual] [--chart] [--capture]"; exit 2;;
 esac
 shift
done
if (( ! consent ));then echo 'Requires --authorized for camera preview on the test device. --capture saves one photo. --chart records one screenshot.';exit 2;fi
[[ $seconds =~ ^[1-9][0-9]*$ ]] && ((seconds>=10)) || exit 2
[[ " ${flags[*]} " != *" --manual "* || " ${flags[*]} " != *" --capture "* ]] || exit 2
devices=$(adb devices)
targets=()
while read -r id state rest; do
 [[ "$state" = device && "$id" != emulator-* && ( -z "$serial" || "$serial" = "$id" ) ]] || continue
 prop(){ adb -s "$id" shell getprop "$1" | tr -d '\r'; }
 [[ $(prop ro.product.model) = *X6833B* && $(prop ro.build.version.sdk) = 34 &&
    $(prop ro.product.cpu.abilist) = *arm64-v8a* && $(prop ro.kernel.qemu) != 1 ]] || continue
 targets+=("$id")
done <<< "$devices"
if ((${#targets[@]}!=1)); then echo 'Need one authorized X6833B Android 14 ARM64. Use --serial if ambiguous.';exit 3;fi
serial=${targets[0]}
device(){ adb -s "$serial" "$@"; }
out=$(mktemp -d "${TMPDIR:-/tmp}/bidik-$(date +%Y%m%d-%H%M%S)-XXXXXX")
echo "Private reports in $out"
{
 for key in ro.product.model ro.build.version.sdk ro.product.cpu.abilist;do device shell getprop "$key";done
 device shell pm list features | grep -E 'camera|sensor' || :
 device shell dumpsys media.camera | grep -Ei 'camera id|availableStreamConfigurations|hardwareLevel|focalLengths|pixelArraySize' || :
 device shell dumpsys sensorservice | grep -iE 'gyroscope|accelerometer' | head -20 || :
} |tee "$out/capabilities.txt"
apk=app/build/outputs/apk
if ((install)); then
 device install -r "$apk/$variant/app-$variant.apk"
 if ((instrument)); then
  device install -r "$apk/debug/app-debug.apk"
  device install -r "$apk/androidTest/debug/app-debug-androidTest.apk"
 fi
fi
if ((instrument)); then
 device shell am instrument -w dev.bidik.camera.debug.test/androidx.test.runner.AndroidJUnitRunner |tee "$out/instrumentation.txt"
 grep -Eq '^OK \([0-9]+ tests?\)' "$out/instrumentation.txt"
fi
# Permission stays under user control. Never grant gallery access.
if ! device shell dumpsys package "dev.bidik.camera.$variant" |grep 'android.permission.CAMERA: granted=true' >/dev/null;then
 device shell am start -n "dev.bidik.camera.$variant/dev.bidik.camera.MainActivity"
 read -r -p "Allow camera preview on the phone, aim at the chart, then press Enter. "
fi
python3 tools/device.py --authorized --serial "$serial" --variant "$variant" --out "$out/benchmark" --seconds "$seconds" "${flags[@]}"
