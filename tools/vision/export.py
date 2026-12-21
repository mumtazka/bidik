"""Export and measure the same frozen network across ORT CPU precisions."""

from data import run, np, records, json, hashlib, Path
import onnx, onnxruntime as ort, time
from onnx import helper as h, numpy_helper as nh, TensorProto as T

out = Path("target/vision-onnx")
out.mkdir(exist_ok=True, parents=True)
obj = json.load(open("app/src/vision/assets/vision.json"))
w = np.asarray(obj["weights"], dtype=np.float32)
units = w[64:].reshape(14, 32)
W = units[:, :30].T
b = units[:, 30]
V = units[:, 31:]
db = np.load("target/vision.npz")
photos = records()
samples = [db[str(r["id"])][:, :30].astype("f") for r in photos if r["split"] == "test"]


# Fixed symmetric INT8 intervals for input and tanh outputs.
def graph(kind):
    nodes = []
    params = []

    def param(name, value):
        params.append(nh.from_array(np.asarray(value), name))
        return name

    def node(op, ins, name, **kw):
        nodes.append(h.make_node(op, ins, [name], **kw))
        return name

    def mul(x, a, k, lim):
        if kind != "int8":
            return node("MatMul", [x, param("w" + k, a.astype(dtype))], "z" + k)
        xs = param("xs" + k, np.float32(lim / 127))
        ws = param("ws" + k, np.float32(abs(a).max() / 127))
        zero = param("zero" + k, np.int8(0))
        wt = param("w" + k, np.rint(a / abs(a).max() * 127).astype("int8"))
        q = node("QuantizeLinear", [x, xs, zero], "q" + k)
        raw = node("MatMulInteger", [q, wt, zero, zero], "dot" + k)
        return node(
            "Mul",
            [
                node("Cast", [raw], "float" + k, to=T.FLOAT),
                node("Mul", [xs, ws], "sc" + k),
            ],
            "z" + k,
        )

    dtype = np.float16 if kind == "fp16" else np.float32
    x = node("Cast", ["input"], "half", to=T.FLOAT16) if kind == "fp16" else "input"
    z = node(
        "Tanh",
        [node("Add", [mul(x, W, "1", 2), param("bias", b.astype(dtype))], "sum")],
        "hidden",
    )
    node("Cast", [mul(z, V, "2", 1)], "score", to=T.FLOAT)
    model = h.make_model(
        h.make_graph(
            nodes,
            "VisionV2Head",
            [h.make_tensor_value_info("input", T.FLOAT, [None, 30])],
            [h.make_tensor_value_info("score", T.FLOAT, [None, 1])],
            params,
        ),
        opset_imports=[h.make_opsetid("", 17)],
        ir_version=9,
    )
    onnx.checker.check_model(model)
    return model.SerializeToString()


refs = []
for r in photos:
    if r["split"] == "test":
        c = run(r, "--vision", "app/src/vision/assets/vision.json", "--candidates")[
            "candidates"
        ]
        refs.append(np.array([q["score"] for q in c]))
print("ORT", ort.__version__, ort.get_available_providers())
for kind in ["fp32", "fp16", "int8"]:
    buf = graph(kind)
    (out / (kind + ".onnx")).write_bytes(buf)
    opt = ort.SessionOptions()
    opt.intra_op_num_threads = 1
    opt.inter_op_num_threads = 1
    opt.add_session_config_entry("session.intra_op.allow_spinning", "0")
    s = ort.InferenceSession(buf, opt, providers=["CPUExecutionProvider"])
    fn = lambda x: s.run(None, {"input": x})[0].ravel()
    outputs = list(map(fn, samples))
    err = max(abs(a - b).max() for a, b in zip(outputs, refs))
    agree = sum(a.argmax() == b.argmax() for a, b in zip(outputs, refs))
    if kind == "fp32":
        assert err < 1e-4
    us = []
    for _ in range(100):
        for x in samples:
            t = time.perf_counter_ns()
            fn(x)
            us.append((time.perf_counter_ns() - t) / 1000)
    print(
        kind,
        len(buf),
        "bytes",
        hashlib.sha256(buf).hexdigest(),
        "max abs",
        err,
        "argmax",
        agree,
        "/",
        len(refs),
        "us p50/p95/p99",
        np.percentile(us, [50, 95, 99]),
    )
    np.save(out / (kind + "-argmax.npy"), np.array([a.argmax() for a in outputs]))
    with (out / "results.jsonl").open("w" if kind == "fp32" else "a") as f:
        f.write(
            json.dumps(
                dict(
                    precision=kind,
                    ort=ort.__version__,
                    sha256=hashlib.sha256(buf).hexdigest(),
                    size=len(buf),
                    max_error=float(err),
                    top1=int(agree),
                    scenes=len(refs),
                    us_p50_p95_p99=np.percentile(us, [50, 95, 99]).tolist(),
                )
            )
            + "\n"
        )
