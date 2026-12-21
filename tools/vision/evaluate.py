"""Frozen-split evaluation and self-contained deployment archive."""

from data import out, assets, np, records, json, hashlib, Path, iou, run, Image
from PIL import ImageOps, ImageDraw
from zipfile import ZipFile, ZIP_DEFLATED

rows = records(True)
tests = [r for r in rows if r["split"] in ("test", "extra")]
model = assets / "vision.json"
for name, sha in json.loads((out / "manifest.json").read_text())["assets"].items():
    assert hashlib.sha256((assets / name).read_bytes()).hexdigest() == sha
grid = Image.new("RGB", (230 * 3, 180 * len(tests)), "#17191b")
draw = ImageDraw.Draw(grid)
scores = []
for i, r in enumerate(tests):
    result = run(r, "--vision", str(model), "--protect")
    selected = (result["proposals"] or [dict(rect=[0, 0, 1, 1])])[0]["rect"]
    src = Image.open("models/cc0/%s.jpg" % r["id"]).convert("RGB")
    for j, (label, rect) in enumerate(
        [
            ("Original", [0, 0, 1, 1]),
            ("Vision V2 + face", selected),
            ("Weak target", r["target"]),
        ]
    ):
        im = ImageOps.contain(
            src.crop(tuple(np.rint(np.array(rect) * (src.size * 2)))), (220, 150)
        )
        grid.paste(im, (230 * j + 5, i * 180 + 24))
        draw.text((230 * j + 5, i * 180 + 3), f"{r['id']}  {label}")
    scores.append(
        dict(
            id=r["id"],
            split=r["split"],
            iou=float(iou(np.array(selected), np.array(r["target"]))),
            faces=result["faces"],
            status=result["status"],
        )
    )
grid.save("target/v2-comparison.jpg", quality=92)
Path("target/v2-results.json").write_text(json.dumps(scores, indent=2))
for split in ("test", "extra"):
    print(
        split,
        "mean weak IoU",
        np.mean([s["iou"] for s in scores if s["split"] == split]),
    )
with ZipFile("target/Bidik-Vision-V2.zip", "w", compression=ZIP_DEFLATED) as z:
    # Deployment contains only public notices, model metadata and selected reports.
    for file in sorted(
        [
            *assets.iterdir(),
            *[
                out / p
                for p in (
                    "manifest.json",
                    "training.json",
                    "README.md",
                    "licenses.jsonl",
                    "holdout.json",
                )
            ],
            *Path("target/vision-onnx").glob("*.onnx"),
            Path("target/vision-onnx/results.jsonl"),
            Path("target/v2-results.json"),
        ]
    ):
        z.write(file, file.name)
