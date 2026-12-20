from pathlib import Path
import sys,tempfile,json,subprocess,statistics,time
sys.path.insert(0,"tests/external")
from check_crops import fixture,check
binary="target/release/frame-cli"
with tempfile.TemporaryDirectory() as d:
    f=Path(d)/"scene.png";out=f.with_suffix(".json")
    cmd=[binary,"--input",str(f),"--json",str(out),"--ratio","4:3"]
    f.write_bytes(b"invalid")
    assert subprocess.run(cmd,capture_output=True).returncode!=0
    fixture(f,320,240,False)
    samples=[]
    for i in range(100):
        start=time.perf_counter()
        subprocess.run(cmd,check=True)
        samples.append((time.perf_counter()-start)*1000)
        data=json.loads(out.read_bytes())
        check(data,320,240,4/3,None,"normal")
        if i==0:gold=data
        assert gold==data
    print("100 host CLI processes, PNG decode and JSON included, ms p50/p95/p99",*[round(sorted(samples)[i],3) for i in [49,94,98]])
    assert subprocess.run(cmd+["--subject","0,0,NaN,1"],capture_output=True).returncode!=0
    print("PASS corrupt file, nonfinite, deterministic repeat")
