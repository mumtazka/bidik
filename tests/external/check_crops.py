"""Portable external smoke test for frame-cli. Python 3.9+, standard library only."""
import json, math, pathlib, random, struct, subprocess, sys, tempfile, zlib

def chunk(tag, data):
    return struct.pack(">I", len(data))+tag+data+struct.pack(">I", zlib.crc32(tag+data))

def fixture(path, w, h, flat):
    rng = random.Random(63990)
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            t = rng.randrange(50)
            if flat:
                pixel = (0,0,0)
            elif x/w>.64 and .1<y/h<.9:
                pixel = (230,225,180) if (x//5+y//6)%2 else (20,20,40)
            elif .04<x/w<.22 and .28<y/h<.68:
                pixel = (105+t,60,58)
            else:
                pixel = (40+t,70+t,85+t)
            raw.extend(pixel)
    path.write_bytes(bytes.fromhex("89504e470d0a1a0a")+chunk(b"IHDR",struct.pack(">2I5B",w,h,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(raw))+chunk(b"IEND",b""))

def require(ok, msg):
    if not ok:
        raise ValueError(msg)

def finite(v):
    return type(v) in (int,float) and math.isfinite(v)

def check(data,w,h,r,subject,mode):
    require(isinstance(data,dict), "expected JSON object")
    require(isinstance(data.get("engine"),str) and data["engine"].strip(), "missing engine")
    ps = data["proposals"]
    require(isinstance(ps,list) and len(ps)<=3, "expected 0..3 proposals")
    if mode=="impossible":
        require(data["status"]=="no_fit" and not ps, "impossible region must yield no_fit")
        return
    if mode=="flat":
        require(data["status"] in ("low_information","keep") and len(ps)<=1,"black scene must abstain")
    else:
        require(data["status"] in ("ok","keep") and 1<=len(ps)<=3,"missing legal framing")
    seen=set()
    last=float("inf")
    for p in ps:
        b=p["rect"]
        require(isinstance(b,list) and len(b)==4 and all(map(finite,b)),"invalid rect")
        x,y,X,Y=b
        require(0<=x<X<=1 and 0<=y<Y<=1,"box out of bounds")
        require(abs((X-x)*w/((Y-y)*h)-r)<1e-4,"wrong physical aspect")
        key=tuple(round(v,5) for v in b)
        require(key not in seen,"duplicate")
        seen.add(key)
        score=p["score"]
        require(finite(score) and score<=last+1e-6,"nonfinite or unordered score")
        last=score
        if subject:
            a,c,A,C=subject
            retained=max(0,min(A,X)-max(a,x))*max(0,min(C,Y)-max(c,y))/((A-a)*(C-c))
            require(retained>=.95-1e-6, "selected subject cut")
        if mode=="flat":
            require(all(abs(a-c)<1e-5 for a,c in zip(b,[0,0,1,1])),"flat frame was cropped")

cases=[
 ("wide",320,240,"4:3",None,"normal"),
 ("portrait",240,320,"3:4",None,"normal"),
 ("protected",320,240,"3:4",(.04,.28,.22,.68),"normal"),
 ("odd",321,239,"1:1",None,"normal"),
 ("infeasible",320,240,"3:4",(0,0,1,1),"impossible"),
 ("dark",320,240,"4:3",None,"flat")]

def run(binary):
    binary=str(pathlib.Path(binary).resolve(strict=True))
    with tempfile.TemporaryDirectory() as tmp:
        for name,w,h,ratio,sub,mode in cases:
            image=pathlib.Path(tmp)/(name+".png")
            out=image.with_suffix(".json")
            fixture(image,w,h,mode=="flat")
            command=[binary,"--input",str(image),"--ratio",ratio,"--json",str(out)]
            if sub:
                command.extend(["--subject",",".join(map(str,sub))])
            a,b=map(int,ratio.split(":"))
            try:
                subprocess.run(command,check=True,timeout=60)
                check(json.loads(out.read_text(encoding="utf8")),w,h,a/b,sub,mode)
            except Exception as exc:
                raise RuntimeError(name+" failed: "+str(exc)) from exc
            print("PASS",name)

def selftest():
    def result(b):
        return dict(status="ok",engine="checker-self-test",proposals=[dict(rect=b,score=.7)])
    for name,w,h,ratio,sub,mode in cases:
        if mode=="flat":
            data=dict(status="low_information",engine="test",proposals=[])
        elif mode=="impossible":
            data=dict(status="no_fit",engine="test",proposals=[])
        else:
            data=result([0,0,{"odd":239/321,"protected":.5625}.get(name,1),1])
        a,b=map(int,ratio.split(":"))
        check(data,w,h,a/b,sub,mode)
    bad=[result([0,0,1.1,1]),result([0,0,.55,1]),result([0,0,0,0]),result([float("nan"),0,1,1]),result([.4375,0,1,1])]
    for data in bad:
        try:
            check(data,320,240,.75,(.04,.28,.22,.68),"normal")
        except ValueError:
            continue
        raise RuntimeError("bad fixture accepted")
    print("Checker self-test PASS: 6 valid and 5 invalid examples. No app tested.")

if __name__=="__main__":
    if len(sys.argv)!=2:
        raise SystemExit("python3 check_crops.py --self-test | PATH_TO_FRAME_CLI")
    if sys.argv[1]=="--self-test":
        selftest()
    else:
        run(sys.argv[1])
