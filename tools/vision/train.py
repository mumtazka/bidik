"""Train PCA + RankNet. --resume restores Adam moments and best validation state."""

from data import out, assets, np, records, json, hashlib, Path, iou, digest
import argparse

cli = argparse.ArgumentParser()
cli.add_argument("--labels", type=Path)
cli.add_argument("--resume", action="store_true")
cli.add_argument("--gpu", action="store_true")
cli.add_argument("--checkpoint-dir", type=Path, default=Path("target"))
args = cli.parse_args()
args.checkpoint_dir.mkdir(exist_ok=True, parents=True)
xp = np
if args.gpu:
    try:
        import cupy as cp

        if cp.cuda.runtime.getDeviceCount():
            xp = cp
    except Exception as ex:
        print("CPU fallback", ex)
cpu = lambda x: x if xp is np else xp.asnumpy(x)
db = np.load("target/vision.npz")
rows = records(True)
assert str(db["source"]) == digest(rows), "dataset changed, rerun data.py"
train = {r["id"]: db[str(r["id"])] for r in rows if r["split"] == "train"}
valid = [db[str(r["id"])] for r in rows if r["split"] == "validation"]
rng = np.random.default_rng(120)
pairs = []
for a in train.values():
    i, j = np.where(a[:, None, -1] - a[None, :, -1] > 0.08)
    hard = np.flatnonzero((a[i, -1] - a[j, -1] < 0.16) & (a[i, -1] > 0.72))
    k = np.r_[rng.choice(len(i), 48), rng.choice(hard if len(hard) else len(i), 16)]
    pairs.extend((a[l, :30], a[r, :30], 1.0) for l, r in zip(i[k], j[k]))
if args.labels:
    for line in args.labels.read_text().splitlines():
        r = json.loads(line)
        if (
            r["mode"] != "training"
            or r["split"] != "train"
            or r["scene_id"] not in train
        ):
            raise ValueError("Only frozen training IDs in training mode permitted")
        if r["preference"] in ["bad", "skip"]:
            continue
        a = train[r["scene_id"]]

        def lookup(key):
            idx = np.where(np.max(abs(a[:, 30:34] - r[key]), axis=1) < 1e-4)[0]
            if not len(idx):
                raise ValueError("unknown crop")
            return a[min(idx, key=lambda i: np.max(abs(a[i, 30:34] - r[key]))), :30]

        pairs.extend(
            [
                (
                    lookup("crop_i"),
                    lookup("crop_j"),
                    {"i": 1.0, "j": 0.0, "tie": 0.5}[r["preference"]],
                )
            ]
            * 16
        )
a, b, y = map(np.asarray, zip(*pairs))
x = np.vstack([a, b])
key = hashlib.sha256(
    x.tobytes()
    + y.tobytes()
    + b"".join(v.tobytes() for v in valid)
    + db["encoder"].tobytes()
).hexdigest()
mu = x.mean(0)
std = np.maximum(x.std(0), 0.04)
x = (x - mu) / std
inactive = x.std(0) < 1e-10
x[:, inactive] = 0
x = xp.asarray(x)
y = xp.asarray(y)


def rank(width):
    rng = np.random.default_rng(120)
    params = list(
        map(
            xp.asarray,
            [
                rng.normal(0, 0.16, (width, 30)),
                np.zeros(width),
                rng.normal(0, 0.1, width),
            ],
        )
    )
    m = [xp.zeros_like(a) for a in params]
    s = [a.copy() for a in m]
    ck = args.checkpoint_dir / ("v2-%s-%s.npz" % (width, key))
    state = dict(epoch=0, best=-1, history=[], step=0)
    arrays = params + m + s
    if args.resume and ck.exists():
        with np.load(ck) as z:
            for i, p in enumerate(arrays):
                p[:] = xp.asarray(z[str(i)])
            state = json.loads(str(z["state"]))
    w, bias, v = params
    for t in range(state["step"] + 1, 401):
        if t - 1 - state["epoch"] >= 100:
            break
        h = xp.tanh(x @ w.T + bias)
        gap = xp.subtract(*xp.split(h @ v, 2))
        g = (1 / (1 + xp.exp(-gap)) - y) / len(gap)
        dy = xp.concatenate([g, -g])
        dh = dy[:, None] * v * (1 - h * h)
        for i, (p, d) in enumerate(zip(params, [dh.T @ x, dh.sum(0), dy @ h])):
            d += 0.002 * p
            m[i][:] = 0.9 * m[i] + 0.1 * d
            s[i][:] = 0.999 * s[i] + 0.001 * d * d
            p -= 0.012 * m[i] / (1 - 0.9**t) / (xp.sqrt(s[i] / (1 - 0.999**t)) + 1e-8)
        if t % 10:
            continue
        W = cpu(w) / std
        W[:, inactive] = 0
        B = cpu(bias) - W @ mu
        V = cpu(v)
        scores = [z[np.argmax(np.tanh(z[:, :30] @ W.T + B) @ V), -1] for z in valid]
        score = float(np.mean(scores))
        state["history"].append(
            [t, score, float(xp.mean(xp.logaddexp(gap, 0) - y * gap))]
        )
        state["step"] = t
        if score > state["best"]:
            weights = np.r_[
                db["encoder"].ravel(),
                np.column_stack([W, B, V]).ravel(),
                np.zeros((14 - width) * 32),
            ].astype("f")
            assert max(abs(weights)) < 100
            state.update(epoch=t, best=score, weights=weights.tolist(), units=width)
        tmp = ck.with_suffix(".tmp.npz")
        np.savez(
            tmp,
            state=json.dumps(state),
            **{str(i): cpu(p) for i, p in enumerate(arrays)},
        )
        tmp.replace(ck)
    print(width, state["best"], state["epoch"])
    return state


states = [rank(w) for w in (6, 14)]
best = max(states, key=lambda z: z["best"])
(out / "training.json").write_text(
    json.dumps(
        dict(
            training_digest=key,
            backend=xp.__name__,
            pairs=len(y),
            experiments=[
                {k: v for k, v in s.items() if k != "weights"} for s in states
            ],
        ),
        indent=2,
    )
    + "\n"
)
(assets / "vision.json").write_text(
    json.dumps(
        dict(schema=3, **{k: best[k] for k in ["epoch", "units", "weights"]}),
        separators=(",", ":"),
    )
)
hashes = {
    p.name: hashlib.sha256(p.read_bytes()).hexdigest()
    for p in assets.iterdir()
    if p.is_file()
}
manifest = dict(
    assets=hashes,
    engine="Bidik Vision V2",
    schema=3,
    precision="FP32",
    architecture="4 PCA projections (4x4, stride 4) + spatial pooling + tanh RankNet",
    training_digest=key,
    license="Intel OpenCV license for face.bin (face-license.txt); PCA and MLP trained locally on CC0 photographs",
    annotations="agent weak crop targets plus optional train-only preferences",
    labels_sha256=hashlib.sha256(args.labels.read_bytes()).hexdigest()
    if args.labels
    else None,
)
(out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
# Uncertain pairs drawn from training scenes only.
u = np.asarray(best["weights"][64:]).reshape(14, 32)
with open("target/uncertain.jsonl", "w") as f:
    for i, a in train.items():
        scores = np.tanh(a[:, :30] @ u[:, :30].T + u[:, 30]) @ u[:, 31]
        j = scores.argmax()
        k = next(
            (k for k in scores.argsort()[::-1] if iou(a[j, 30:34], a[k, 30:34]) < 0.8),
            None,
        )
        if k is not None:
            f.write(
                json.dumps(
                    dict(
                        scene_id=i,
                        crop_i=a[j, 30:34].tolist(),
                        crop_j=a[k, 30:34].tolist(),
                        gap=scores[j] - scores[k],
                    )
                )
                + "\n"
            )
