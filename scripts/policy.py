import json,pathlib,sys,hashlib
root=pathlib.Path(__file__).resolve().parents[1]
manifest=json.loads((root/"models/manifest.json").read_text())
if manifest.get("release")!=[]:
    raise SystemExit("New release model requires rights and runtime review")
for f in (root/"app/src").rglob("*"):
    if not f.is_file():continue
    if f.suffix.lower() in [".pth",".onnx",".pt",".tflite",".safetensors",".keystore",".jks"]:
        raise SystemExit("Unapproved asset "+f.name)
    if f.name=="ranker.json":
        if f.parent!=root/"app/src/research/assets" or hashlib.sha256(f.read_bytes()).hexdigest()!=manifest["linear"].get("research_sha256"):
            raise SystemExit("Research ranker must be isolated and hash pinned")
