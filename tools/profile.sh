#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=${1:?Output directory}
mkdir -p "$out"
cargo build -q --release -p frame-tracking --example profile
python3 - <<'PY'
from PIL import Image,ImageOps
for i in [809,824,805,66,818]:
    im=ImageOps.fit(Image.open(f'models/cc0/{i}.jpg').convert('L'),(320,240))
    open(f'target/{i}.y','wb').write(im.tobytes())
PY
cpu=$(python3 -c 'import os; print(min(os.sched_getaffinity(0)))')
bench=target/release/examples/profile
for n in 809 824 805 66 818;do
 if [[ -n ${BEFORE:-} ]];then taskset -c "$cpu" "$BEFORE" target/$n.y >"$out/$n-before.csv";fi
 taskset -c "$cpu" "$bench" target/$n.y >"$out/$n.csv"
done
taskset -c "$cpu" yes >/dev/null &
load=$!
trap 'kill "$load" 2>/dev/null || :' EXIT
if [[ -n ${BEFORE:-} ]];then taskset -c "$cpu" "$BEFORE" target/809.y >"$out/loaded-before.csv";fi
taskset -c "$cpu" "$bench" target/809.y >"$out/loaded.csv"
