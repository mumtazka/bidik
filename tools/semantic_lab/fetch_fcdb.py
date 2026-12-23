"""Fetch bounded FCDB sample for local research, not distribution."""
import argparse,concurrent.futures,json,random,urllib.request
from pathlib import Path
from PIL import Image
BASE='https://raw.githubusercontent.com/yiling-chen/flickr-cropping-dataset/master/'
def get(url,timeout=15):
    req=urllib.request.Request(url,headers={'User-Agent':'Bidik research dataset evaluation'})
    with urllib.request.urlopen(req,timeout=timeout) as r:return r.read()
def main():
    ap=argparse.ArgumentParser();ap.add_argument('--split',choices=['train','test'],required=True)
    ap.add_argument('--out',type=Path,required=True);ap.add_argument('--limit',type=int)
    a=ap.parse_args();a.out.mkdir(exist_ok=True,parents=True)
    ann_test=json.loads(get(BASE+'cropping_testing_set.json'))
    if a.split=='test':
        entries=ann_test;seed=20261223;limit=a.limit or 80
    else:
        forbidden={r['flickr_photo_id'] for r in ann_test}
        entries=[r for r in json.loads(get(BASE+'cropping_training_set.json')) if r['flickr_photo_id'] not in forbidden]
        seed=231226;limit=a.limit or 220
    random.Random(seed).shuffle(entries)
    def fetch(r):
        try:
            f=a.out/f"{r['flickr_photo_id']}.jpg"
            f.write_bytes(get(r['url']))
            with Image.open(f) as im:
                w,h=im.size;im.verify()
            x,y,u,v=r['crop']
            if not(0<=x<u<=w and 0<=y<v<=h):return None
            return r|{'file':str(f.resolve()),'size':[w,h]}
        except (OSError,ValueError):return None
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        rows=[r for r in pool.map(fetch,entries[:limit]) if r]
    (a.out/'sample.json').write_text(json.dumps(rows,indent=2))
    print('valid',len(rows),'of',limit)
if __name__=='__main__':main()
