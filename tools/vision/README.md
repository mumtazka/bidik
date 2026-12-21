# Vision V2 training

Run in a disposable copy of the project. Training replaces the QA/research asset, manifest and reports. Use Python 3.13, Rust from rust-toolchain.toml and the CPU dependencies pinned for Rank8.

```sh
python -m pip install -r tools/rank/requirements.txt
bash tools/vision/run.sh --resume
```

The notebook accepts a project checkout or source archive. Optional CLI arguments include `--gpu` for CuPy with NumPy fallback, `--checkpoint-dir PATH` and `--labels TRAINING.jsonl` for Preference Lab. Checkpoints store Adam moments, best weights and history. Label votes i/j/tie use targets 1/0/0.5 with 16-fold weighting, bad/skip contribute nothing. Benchmark IDs and modes fail closed. Default training draws 48 random and 16 difficult ordered pairs per training scene. Use `target/uncertain.jsonl` for follow-up annotations. No human votes entered the supplied model.

Add reviewed CC0 entries to models/photos.json with matching files under models/cc0. Keep variants of one scene and known photographers together. The optional preferred field accepts multiple normalized boxes. data.py verifies declared rights, hashes, unique URLs and IDs, rejects close dHash matches and pins the holdouts. Check the original source rights separately. The candidate cache stores 30 features, normalized l/t/r/b and best weak-reference IoU per row. All trainable filters and normalization statistics come solely from training images.

Outputs include `target/Bidik-Vision-V2.zip`, `target/v2-comparison.jpg`, and ORT results under target/vision-onnx. The desktop run passed including resume. All six notebook code cells ran on the local CPU with BIDIK_LOCAL_READY=1 and preinstalled dependencies. Google Colab and CUDA remain unverified. See models/v2/README.md for limitations.

For the separate encoder experiment, run the replay described in tools/extension/README.md or use the bundled extension folder under artefak-lokal/1.2.0. After building frame-cli in release mode, run `OPENBLAS_NUM_THREADS=1 python tools/vision/expanded.py artefak-lokal/1.2.0/extension/manifest.json`. The script uses a temporary workspace and writes target/expanded-encoder.zip. Only the PCA fit uses these additional scenes.
