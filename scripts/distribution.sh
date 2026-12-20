#!/usr/bin/env bash
set -euo pipefail
: "${BIDIK_UPLOAD_KEY:?owner-authorized file outside repository}"
: "${BIDIK_ALIAS:?}" "${BIDIK_STORE_PASS:?}" "${BIDIK_KEY_PASS:?}" "${BIDIK_APPROVED_SHA256:?}"
cd "$(dirname "$0")/.."
[[ $(realpath "$BIDIK_UPLOAD_KEY") != "$PWD/"* ]]
fingerprint() {
 keytool -J-Duser.language=en -J-Duser.country=US "$@" | awk '/SHA256:/{gsub(":","",$2);print $2;exit}'
}
actual=$(fingerprint -list -v -keystore "$BIDIK_UPLOAD_KEY" -alias "$BIDIK_ALIAS" -storepass:env BIDIK_STORE_PASS)
[[ $actual =~ ^[0-9A-F]{64}$ && "$actual" == "$BIDIK_APPROVED_SHA256" ]]
[[ "${BIDIK_ABI:-arm64-v8a}" == arm64-v8a ]]
./gradlew bundleRelease
src=app/build/outputs/bundle/release/app-release.aab
python3 tools/package.py "$src"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
jarsigner -signedjar "$tmp/upload.aab" -keystore "$BIDIK_UPLOAD_KEY" -storepass:env BIDIK_STORE_PASS -keypass:env BIDIK_KEY_PASS "$src" "$BIDIK_ALIAS"
jarsigner -J-Duser.language=en -verify "$tmp/upload.aab" | grep 'jar verified'
[[ $(fingerprint -printcert -jarfile "$tmp/upload.aab") == "$actual" ]]
java -jar "${BUNDLETOOL:?}" validate --bundle="$tmp/upload.aab"
cp "$tmp/upload.aab" app/build/outputs/upload.aab
