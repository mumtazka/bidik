#!/usr/bin/env bash
# Install only locally-generated research models into the separately named debuggable coach app.
set -euo pipefail
if [[ $# != 2 ]]; then echo "usage: $0 <adb-serial> <private-model-directory>" >&2; exit 2; fi
serial=$1
model=$2
pkg=dev.bidik.camera.research
[[ -f "$model/encoder.onnx" && -f "$model/rank-head.json" ]]
python3 - "$model" <<'PY'
import json,hashlib,sys,pathlib,math
p=pathlib.Path(sys.argv[1])
h=json.loads((p/'rank-head.json').read_text())
assert h['schema'] in (1,2) and h['channels']==104 and h['size']==28
n = 641 if h['schema']==1 else 641*24
assert len(h['weights'])==n and all(math.isfinite(x) for x in h['weights']) and math.isfinite(h['bias'])
assert math.isfinite(h.get('minimum_gain',0))
if h['schema']==2:
    assert h['hidden']==24
    for k in ('hidden_bias','output_weights'):
        assert len(h[k])==24 and all(math.isfinite(x) for x in h[k])
assert hashlib.sha256((p/'encoder.onnx').read_bytes()).hexdigest()==h['encoder_sha256']
PY
adb -s "$serial" shell run-as "$pkg" id >/dev/null
adb -s "$serial" shell am force-stop "$pkg"
adb -s "$serial" shell run-as "$pkg" mkdir -p files/coach
# Write into the private app sandbox, not shared storage or production APK assets.
adb -s "$serial" exec-in "run-as $pkg sh -c 'cat > files/coach/encoder.onnx.tmp'" < "$model/encoder.onnx"
adb -s "$serial" exec-in "run-as $pkg sh -c 'cat > files/coach/rank-head.json.tmp'" < "$model/rank-head.json"
adb -s "$serial" shell run-as "$pkg" mv files/coach/encoder.onnx.tmp files/coach/encoder.onnx
adb -s "$serial" shell run-as "$pkg" mv files/coach/rank-head.json.tmp files/coach/rank-head.json
adb -s "$serial" shell am start -n "$pkg/dev.bidik.camera.MainActivity"
echo "Research build: scan a scene and inspect the local AI engine label."
