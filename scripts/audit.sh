#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bin="$ANDROID_HOME/build-tools/36.0.0"
tool=${BUNDLETOOL:?path to bundletool 1.18.2 jar}
out=app/build/outputs
aab="$out/bundle/release/app-release.aab"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for v in qa debug release research; do
 path="$out/apk/$v/app-$v"
 if [[ $v = release ]]; then path+=-unsigned;fi
 apk=$path.apk
 sha256sum "$apk"
 "$bin/zipalign" -c -P 16 -v 4 "$apk" >"$tmp/check"
 tail -1 "$tmp/check"
 "$bin/aapt" dump badging "$apk" |grep -E '^package:|SdkVersion|sdkVersion|native-code|launchable-activity'
 "$bin/aapt" dump permissions "$apk" >"$tmp/perms"
 cat "$tmp/perms"
 if grep 'uses-permission' "$tmp/perms"|grep -vE 'android.permission.CAMERA|android.permission.INTERNET|DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'; then exit 1;fi
 if [[ $v != release ]]; then "$bin/apksigner" verify --verbose --print-certs "$apk"
 elif "$bin/apksigner" verify "$apk" 2>/dev/null; then exit 2;fi
 python3 tools/package.py "$apk" "$v"
done
python3 tools/package.py "$aab" release
sha256sum "$aab"
java -jar "$tool" validate --bundle="$aab"
java -jar "$tool" dump config --bundle="$aab" >"$tmp/config"
grep -i 'alignment' "$tmp/config"
grep -q 'PAGE_ALIGNMENT_16K' "$tmp/config"
echo '{"supportedAbis":["arm64-v8a"],"supportedLocales":["id","en"],"screenDensity":420,"sdkVersion":34}' >"$tmp/device.json"
keytool -genkeypair -noprompt -keystore "$tmp/lab.p12" -storetype PKCS12 \
 -storepass android -alias androiddebugkey -dname 'CN=Bidik bundle audit' \
 -keyalg RSA -keysize 2048 -validity 2
java -jar "$tool" build-apks --bundle="$aab" --output="$tmp/lab.apks" --device-spec="$tmp/device.json" --ks="$tmp/lab.p12" --ks-pass=pass:android --ks-key-alias=androiddebugkey --key-pass=pass:android
unzip -l "$tmp/lab.apks"
java -jar "$tool" get-size total --apks="$tmp/lab.apks"
