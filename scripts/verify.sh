#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
date -u
git rev-parse HEAD 2>/dev/null || echo 'unpacked source'
case ${1:-all} in
 host)
 cargo fmt --all --check
 cargo clippy --locked --workspace --all-targets -- -D warnings
 cargo test --locked --workspace -- --nocapture
 cargo build --locked --release -p frame-cli
 python3 tests/external/check_crops.py --self-test
 python3 tests/external/check_crops.py "$PWD/target/release/frame-cli"
 python3 tools/train.py --smoke
 python3 tools/regression.py
 python3 tools/test_device.py;;
 android) ./gradlew testDebugUnitTest lintDebug assembleDebug assembleQa assembleRelease bundleRelease assembleDebugAndroidTest assembleResearch;;
 device)
 : "${ANDROID_SERIAL:?only authorized lab emulator}"
 [[ "$ANDROID_SERIAL" == emulator-* ]]
 ./gradlew connectedDebugAndroidTest;;
 release) scripts/audit.sh;;
 all) "$0" host; "$0" android; "$0" release;;
 *) exit 2;;
esac
