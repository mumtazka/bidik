#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 scripts/policy.py
abi=${BIDIK_ABI:-arm64-v8a}
case $abi in
 arm64-v8a) triple=aarch64-linux-android;;
 x86_64) triple=x86_64-linux-android;;
 *) exit 2;;
esac
ndk="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
linker="${BIDIK_LINKER:-$bin/${triple}26-clang}"
export RUSTFLAGS="--remap-path-prefix=$HOME=/build --remap-path-prefix=$PWD=/src ${BIDIK_FLAGS:-} -C linker=$linker -C link-arg=-Wl,-z,max-page-size=16384"
cargo build ${BIDIK_BUILD_STD:+-Zbuild-std=std,panic_unwind} --locked --release -j2 --target "$triple" -p frame-jni
mkdir -p "$1/$abi"
"${BIDIK_STRIP:-$bin/llvm-strip}" --strip-unneeded "target/$triple/release/libframe_jni.so" -o "$1/$abi/libframe_jni.so"
