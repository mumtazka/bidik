import json,pathlib,sys,hashlib
root=pathlib.Path(__file__).resolve().parents[1]
manifest=json.loads((root/"models/manifest.json").read_text())
if manifest.get("release")!=["rank8"]:
    raise SystemExit("Unapproved release list")
for f in (root/"app/src").rglob("*"):
    if not f.is_file():continue
    if f.suffix.lower() in [".pth",".onnx",".pt",".tflite",".safetensors",".keystore",".jks"]:
        raise SystemExit("Unapproved asset "+f.name)
    if "assets" in f.parts and "androidTest" not in f.parts:
        if f != root/"app/src/main/assets/rank8.json" or hashlib.sha256(f.read_bytes()).hexdigest()!=manifest["rank8"]["sha256"]:
            raise SystemExit("Asset outside allowlist "+f.name)
if not (root/"app/src/main/assets/rank8.json").is_file():raise SystemExit("Missing Rank8")
