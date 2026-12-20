"""Local CPU pairwise logistic ranker. Paths relative to working directory."""
import argparse, hashlib, json, math, subprocess, tempfile
from pathlib import Path
cli = "target/release/frame-cli"

def extract(record, rect, model=None):
    with tempfile.TemporaryDirectory() as folder:
        out = Path(folder)/"result"
        args = [cli,"--input",record["file"],"--ratio",record["requested_ratio"],"--json",str(out),"--features",",".join(map(str,rect))]
        if record.get("subject"):
            args += ["--subject",",".join(map(str,record["subject"]))]
        if model:
            args += ["--model",str(model)]
        subprocess.run(args,check=True,timeout=30)
        return json.loads(out.read_text())

def train(rows,rights,out):
    folds=[[],[],[]]
    owners={}
    for r in rows:
        group=r["photographer_group"]
        if not group or not r["scene_id"] or r["rights_id"] not in rights or r["preference"] not in ("i","j","tie"):
            raise ValueError("missing provenance or preference")
        digest=hashlib.sha256(Path(r["file"]).read_bytes()).hexdigest()
        if digest not in rights[r["rights_id"]]:
            raise ValueError("file not approved")
        for key in (r["scene_id"],digest,r.get("family",r["scene_id"])):
            if owners.setdefault(key,group)!=group:
                raise ValueError("scene/family crosses photographer groups")
        fold=int(hashlib.sha256(group.encode()).hexdigest(),16)%10
        a,b=[extract(r,r["crop_"+i])["features"] for i in "ij"]
        if not a or not b or a==b:
            raise ValueError("invalid, protected or identical pair")
        sign=-1 if r["preference"]=="j" else 1
        folds[min(2,max(0,fold-7))].append(([sign*(x-y) for x,y in zip(a,b)],r["preference"]=="tie"))
    if not all(folds):
        raise ValueError("need nonempty train, validation and test groups")
    w=[0.]*6
    def dot(x):return sum(a*b for a,b in zip(w,x))
    for _ in range(60):
        for x,tie in folds[0]:
            d=dot(x)
            grad=2*d if tie else -1/(1+math.exp(min(50,d)))
            w=[v-0.04*(grad*f+0.001*v) for v,f in zip(w,x)]
    losses=[sum(dot(x)**2 if tie else math.log1p(math.exp(-dot(x))) for x,tie in fold)/len(fold) for fold in folds]
    out.write_text(json.dumps(dict(schema=1,weights=w,release=False,counts=list(map(len,folds)),losses=losses),allow_nan=False))
    print("train/val/test",out.read_text(),"sha256",hashlib.sha256(out.read_bytes()).hexdigest())

def smoke():
    import sys
    sys.path.insert(0,"tests/external")
    from check_crops import fixture
    with tempfile.TemporaryDirectory() as folder:
        rows=[]
        rights={"synthetic":[]}
        for i in range(30):
            path=Path(folder)/f"{i}.png"
            fixture(path,96+i,80,False)
            rights["synthetic"].append(hashlib.sha256(path.read_bytes()).hexdigest())
            rows.append(dict(scene_id=str(i),photographer_group=str(i),file=str(path),requested_ratio=f"{96+i}:80",crop_i=[0.4,0.2,1,0.8],crop_j=[0,0,1,1],preference="tie" if i%6==0 else "i",rights_id="synthetic"))
        model=Path(folder)/"ranker.json"
        train(rows,rights,model)
        res=extract(rows[0],rows[0]["crop_i"],model)
        assert res["engine"]=="linear" and res["proposals"]
        p=res["proposals"][0]
        assert abs(p["score"]-sum(x*y for x,y in zip(p["features"],json.loads(model.read_text())["weights"])))<1e-8
        model.write_text('{"schema":1,"weights":[1e999]}')
        assert extract(rows[0],rows[0]["crop_i"],model)["engine"]=="heuristic"
        print("PASS synthetic train/export/Rust inference and invalid model fallback")
if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--smoke",action="store_true")
    parser.add_argument("--pairs",type=Path)
    parser.add_argument("--rights",type=Path)
    parser.add_argument("--out",type=Path)
    a=parser.parse_args()
    if a.smoke:smoke()
    else:train([json.loads(line) for line in a.pairs.read_text().splitlines()],json.loads(a.rights.read_text()),a.out)
