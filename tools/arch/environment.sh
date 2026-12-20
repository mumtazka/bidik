# Source from project root only on Arch rustc 1.100.1 without rustup.
# Use the full, verified NDK installed by Android SDK Manager.
export BIDIK_LINKER="$PWD/tools/arch/link"
export BIDIK_STRIP=/usr/bin/llvm-strip
export BIDIK_BUILD_STD=1
export RUSTC_BOOTSTRAP=1
export __CARGO_TESTS_ONLY_SRC_ROOT="${BIDIK_RUST_SOURCE:?path to rust-src-1.100.1}/rust-src/lib/rustlib/src/rust/library"
export ARCH=aarch64
if [[ ${BIDIK_ABI:-} == x86_64 ]];then export ARCH=x86_64;fi
