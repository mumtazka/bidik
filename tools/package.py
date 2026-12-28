import sys,zipfile,tempfile,pathlib,subprocess,json
assert json.load(open("models/manifest.json"))["release"]==["rank8"]
with zipfile.ZipFile(sys.argv[1]) as z,tempfile.TemporaryDirectory() as d:
    libs=[]
    import hashlib
    prefix="base/" if sys.argv[1].endswith(".aab") else ""
    key=prefix+"assets/rank8.json"
    assert hashlib.sha256(z.read(key)).hexdigest()==json.load(open("models/manifest.json"))["rank8"]["sha256"]
    print("Rank8 SHA-256 OK")
    research=json.load(open("models/v2/manifest.json"))["assets"]
    extras=set()
    if len(set(z.namelist()))!=len(z.namelist()):raise ValueError("duplicate entry")
    if sys.argv[2] in {"debug","qa","research","release"}:
        for f,digest in research.items():
            path=prefix+"assets/"+f
            if hashlib.sha256(z.read(path)).hexdigest()!=digest:raise ValueError(path)
            extras.add(path)
    print("Experimental assets",sorted(extras))
    for name in z.namelist():
        if name in extras:continue
        if name in (key,"assets/dexopt/baseline.prof","assets/dexopt/baseline.profm"):continue
        if name.startswith(("assets/","base/assets/")):raise ValueError(name)
        if name.lower().endswith((".pth",".pt",".onnx",".tflite",".jks",".keystore","ranker.json",".safetensors")):
            raise ValueError(name)
        if name.endswith(".so"):
            libs.append(name)
            if b"/home/" in z.read(name) and name.endswith("libframe_jni.so"):raise ValueError("private build path")
            path=pathlib.Path(d)/"lib.so"
            path.write_bytes(z.read(name))
            output=subprocess.check_output(["readelf","-lW",path],text=True)
            load=[int(x.split()[-1],16) for x in output.splitlines() if x.strip().startswith("LOAD")]
            print(name,"LOAD",load)
            if not load or min(load)<16384:raise ValueError("alignment")
            if "libframe_jni.so" in name:
                symbols=subprocess.check_output(["readelf","--dyn-syms","-W",path],text=True)
                for f in ("track","scan","luma","faces","candidates"):
                    assert "Java_dev_bidik_camera_Native_"+f in symbols
    assert any(x.endswith("arm64-v8a/libframe_jni.so") for x in libs)
    assert all("/arm64-v8a/" in x for x in libs)
