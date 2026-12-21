"""License / split audit and shared projection fitting, no network access."""

import sys

sys.path.insert(0, "tools/rank")
from prepare import Image, Path, run, records, iou, np, json, hashlib

out = Path("models/v2")
assets = Path("app/src/vision/assets")


def read(r):
    a = Image.open("models/cc0/%s.jpg" % r["id"]).convert("L")
    a.thumbnail((320, 320))
    return a


def fit(rows):
    cov = np.zeros((16, 16))
    for r in rows:
        if r["split"] != "train":
            continue
        im = np.asarray(read(r), dtype=float) / 255
        i = np.arange(192)
        x = im[(i * len(im) // 192)[:, None], i * im.shape[1] // 192]
        x = x.reshape(48, 4, 48, 4).transpose(0, 2, 1, 3).reshape(-1, 16)
        x -= x.mean(1, keepdims=True)
        cov += x.T @ x
    p = np.linalg.eigh(cov)[1][:, -4:].T.copy()
    return (p * np.sign(p[np.arange(4), abs(p).argmax(1)])[:, None]).astype("f")


def validate(rows):
    fingerprints = {}
    by_creator = {}
    for r in rows:
        a = np.asarray(read(r).resize((9, 8)))
        dh = int.from_bytes(np.packbits(a[:, 1:] > a[:, :-1]), "big")
        for other, i in fingerprints.items():
            if (dh ^ other).bit_count() <= 6:
                raise ValueError(("review near duplicates", i, r["id"]))
        fingerprints[dh] = r["id"]
        r.update(
            scene_group=r["id"],
            photographer_group=r["creator"],
            dhash=f"{dh:016x}",
            usage="CC0 1.0",
            preferred=r.get("preferred", [r["target"]]),
            annotation_source="agent weak ROI, no human MOS",
        )
        if r["creator"]:
            by_creator.setdefault(r["creator"], set()).add(r["split"])
        for l, t, u, b in ([r["subject"]] if r["subject"] else []) + r["preferred"]:
            assert 0 <= l < u <= 1 and 0 <= t < b <= 1
    overlap = {k: sorted(v) for k, v in by_creator.items() if len(v) > 1}
    print("Photographer/agency overlap in historical split", overlap)
    lock = out / "holdout.json"
    frozen = {
        str(r["id"]): [r["sha256"], r["split"]]
        for r in rows
        if r["split"] in ("test", "extra")
    }
    if lock.exists():
        assert frozen == json.loads(lock.read_text()), "holdout changed"
    else:
        lock.write_text(json.dumps(frozen, indent=2) + "\n")
    (out / "licenses.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows))


def digest(rows):
    return hashlib.sha256(json.dumps(rows, sort_keys=True).encode()).hexdigest()


if __name__ == "__main__":
    rows = records(True)
    source = digest(rows)
    validate(rows)
    # The expansion experiment writes its input only in an isolated workspace.
    extension = json.loads(Path("target/unlabeled.json").read_text()) if "--expanded" in sys.argv else []
    encoder = fit(rows + extension)
    p = Path("target/pca.json")
    p.write_text(
        json.dumps(
            dict(schema=3, weights=np.r_[encoder.ravel(), np.zeros(448)].tolist())
        )
    )
    db = {}
    for r in rows:
        c = run(r, "--vision", str(p), "--candidates")["candidates"]
        rects = np.array([k["rect"] for k in c])
        y = iou(rects[:, None, :], np.array(r["preferred"])).max(axis=1)
        d = np.column_stack([[k["x"] for k in c], rects, y])
        assert d.shape[1] == 35 and np.isfinite(d).all()
        db[str(r["id"])] = d
    np.savez("target/vision.npz", encoder=encoder, source=source, **db)
    print(len(rows), "unique scenes,", sum(map(len, db.values())), "candidates")
