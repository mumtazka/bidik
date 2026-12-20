import json,pathlib,sys,hashlib
root=pathlib.Path(__file__).resolve().parents[1]
manifest=json.loads((root/"models/manifest.json").read_text())
if manifest.get("release")!=["rank8"]:
    raise SystemExit("Unapproved release list")
allowed={root/"app/src/main/assets/rank8.json":manifest["rank8"]["sha256"]}
research=json.loads((root/"models/v2/manifest.json").read_text())["assets"]
if set(research)!={"vision.json","face.bin","face-license.txt"}:
    raise SystemExit("Invalid research asset names")
allowed.update({root/"app/src/vision/assets"/k:v for k,v in research.items()})
for f in (root/"app/src").rglob("*"):
    if not f.is_file():continue
    if f.suffix.lower() in [".pth",".onnx",".pt",".tflite",".safetensors",".keystore",".jks"]:
        raise SystemExit("Unapproved asset "+f.name)
    if "assets" in f.parts and "androidTest" not in f.parts:
        if f not in allowed or hashlib.sha256(f.read_bytes()).hexdigest()!=allowed.pop(f):
            raise SystemExit("Asset outside allowlist "+f.name)
if allowed:raise SystemExit("Missing model assets "+str(list(allowed)))
