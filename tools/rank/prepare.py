"""Validate the local CC0 snapshot, extract the actual Rust candidate features."""
import json,hashlib,subprocess,tempfile
from pathlib import Path
from PIL import Image
import numpy as np
def iou(a,b):
    inter=np.maximum(0,np.minimum(a[...,2:],b[...,2:])-np.maximum(a[...,:2],b[...,:2])).prod(-1)
    area=lambda x:(x[...,2:]-x[...,:2]).prod(-1)
    return inter/(area(a)+area(b)-inter)
def run(r,*args):
    with tempfile.TemporaryDirectory() as d:
        img=Image.open('models/cc0/%s.jpg'%r['id']).convert('L')
        img.thumbnail((320,320))
        img.save(d+'/in.png')
        subprocess.run(['target/release/frame-cli','--input',d+'/in.png','--ratio','%s:%s'%img.size,'--json',d+'/result',*args],check=True)
        return json.load(open(d+'/result'))
def records(extra=False):
    rows=json.load(open('models/photos.json'))
    if extra:rows+=json.load(open('models/extra.json'))
    seen=set()
    for r in rows:
        digest=hashlib.sha256(Path('models/cc0/%s.jpg'%r['id']).read_bytes()).hexdigest()
        assert r['license']=='cc0' and digest==r['sha256'] and r['license_url'].startswith('https://creativecommons.org/publicdomain/zero/')
        for key in (digest,r['foreign_landing_url'],r['id']):
            assert key not in seen
            seen.add(key)
        x,y,u,v=r['target']
        assert 0<=x<u<=1 and 0<=y<v<=1 and r['split'] in ['train','validation','test','extra']
    return rows
if __name__=='__main__':
    out={}
    for r in records():
        pp=run(r,'--improved','--candidates')['candidates']
        x=np.array([p['x'] for p in pp])
        assert x.shape[1]==14 and np.isfinite(x).all()
        out[str(r['id'])]=np.column_stack([x,iou(np.array([p['rect'] for p in pp]),np.array(r['target']))])
    np.savez('target/scenes.npz',**out)
    print(len(out),'verified images')
