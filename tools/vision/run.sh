#!/usr/bin/env bash
# From project root. Additional arguments go to train.py.
set -euo pipefail
export OPENBLAS_NUM_THREADS=1
cargo build --locked --release -p frame-cli
python tools/vision/data.py
python tools/vision/train.py "$@"
python tools/vision/export.py
python tools/vision/evaluate.py
