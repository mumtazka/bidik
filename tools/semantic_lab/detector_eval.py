"""Research-only RGB detector + semantic scoring. Not used by Android production.

Run from repo root. Model provided externally: no model download or redistribution
in this script. Scores use only detector output + existing Rust candidate features.
"""
import argparse, csv, json, sys, time
from pathlib import Path
from PIL import Image, ImageDraw
import numpy as np
import mediapipe as mp
from mediapipe.tasks.python import vision
from mediapipe.tasks.python.core.base_options import BaseOptions
sys.path.insert(0, str(Path(__file__).parent.parent / "rank"))
from prepare import records, run, iou

FULL = np.array([0.,0.,1.,1.])
def area(a):
    return float(np.prod(np.maximum(a[2:]-a[:2],0)))
def overlap(a,b):
    return area(np.r_[np.maximum(a[:2],b[:2]),np.minimum(a[2:],b[2:])])
def retention(a,b):
    return overlap(a,b)/max(area(b),1e-8)
def subject_from_detection(detections):
    valid=[d for d in detections if d['confidence']>=.4 and .015<=area(np.array(d['box']))<=.98]
    if not valid: return None,[]
    # Scores rank confidence and prominence; no use of annotated category.
    def importance(d):
        b=np.array(d['box']); center=(b[:2]+b[2:])/2
        return d['confidence']*np.sqrt(area(b))*(1-.25*np.linalg.norm(center-.5))
    valid.sort(key=importance,reverse=True)
    primary=valid[0]
    group=[primary]
    if primary['label']=='person':
        group += [d for d in valid[1:] if d['label']=='person' and importance(d)>=.17*importance(primary)]
    elif len(valid)>1 and importance(valid[1])>=.65*importance(primary):
        group += [d for d in valid[1:] if importance(d)>=.65*importance(primary)]
    boxes=np.array([d['box'] for d in group])
    return np.r_[boxes[:,:2].min(0),boxes[:,2:].max(0)],group

def semantic_crop(proposals, subject, group, baseline):
    if subject is None: return baseline,'uncertain fallback'
    multi=len(group)>1
    person=group[0]['label']=='person'
    # Desired spacing instead of maximizing detail or minimizing empty space.
    # If group dominates a frame, preserve it. No crop may cut the selected box.
    goal=.40 if multi else .31 if person else .36
    def score(p):
        box=np.array(p['rect']); w,h=box[2:]-box[:2]
        if retention(box,subject)<.995: return -np.inf
        x,y=(subject[:2]-box[:2])/[w,h]
        r,b=(subject[2:]-box[:2])/[w,h]
        margins=np.array([x,y,1-r,1-b])
        occ=area(subject)/area(box)
        cx=(x+r)/2; cy=(y+b)/2
        # Composition must work in multiple styles: centered / thirds.
        align_x=min(abs(cx-.5),abs(cx-1/3),abs(cx-2/3))
        align_y=abs(cy-.5)
        margin_pen=np.maximum(np.array([.06,.06,.06,.06])-margins,0).sum()
        f=p['x']
        # absolute occupancy preference, contextual edge safety and a mild resolution penalty.
        return (0.25*f[2]+0.12*f[7]+0.10*f[8]+0.08*f[10]
                -0.85*abs(occ-goal)-.55*align_x-.35*align_y
                -2.2*margin_pen+.08*np.sqrt(area(box)))
    filtered=[p for p in proposals if np.isfinite(score(p))]
    if not filtered: return FULL,'preserve full'
    best=max(filtered,key=score)
    # Keep existing frame whenever improvement is not meaningful.
    full=next((p for p in filtered if np.allclose(p['rect'],FULL)),None)
    if full is not None and score(best)-score(full)<.025: return FULL,'keep'
    return np.array(best['rect']),'semantic'
def detect(detector,image):
    arr=np.array(image.convert('RGB'))
    start=time.perf_counter()
    result=detector.detect(mp.Image(image_format=mp.ImageFormat.SRGB,data=arr))
    ms=(time.perf_counter()-start)*1000
    w,h=image.size
    detections=[]
    for d in result.detections:
        b=d.bounding_box;c=d.categories[0]
        box=np.clip([b.origin_x/w,b.origin_y/h,(b.origin_x+b.width)/w,(b.origin_y+b.height)/h],0,1)
        if area(box)>0:detections.append(dict(label=c.category_name,confidence=c.score,box=box.tolist()))
    return detections,ms

def extract(p):
    return np.array(p['proposals'][0]['rect']) if p['proposals'] else FULL
def contact(rows,out):
    W=1200; H=180*len(rows)+55
    canvas=Image.new('RGB',(W,H),'#141820'); draw=ImageDraw.Draw(canvas)
    headers=['Scene / detected subject','Context 1.1 default','Rank8 experimental','RGB semantic prototype']
    for j,h in enumerate(headers):draw.text((j*300+10,12),h,fill='white')
    for k,r in enumerate(rows):
        im=Image.open('models/cc0/%s.jpg'%r['id']).convert('RGB')
        for j,(key,rect) in enumerate([('subject',FULL),('context',r['context']),('rank8',r['rank8']),('semantic',r['semantic'])]):
            draw.text((j*300+10,k*180+35),f"{r['id']} {r['category']}" if j==0 else f"crop {area(np.array(rect))*100:.0f}% | retained {r[key+'_ret']*100:.0f}%",fill='white')
            pic=im.copy()
            if j==0 and r['subject'] is not None:
                q=np.array(r['subject'])*[*pic.size,*pic.size]
                ImageDraw.Draw(pic).rectangle(tuple(q),outline='#9cff68',width=4)
            if j:pic=pic.crop(tuple(np.rint(np.array(rect)*[*pic.size,*pic.size]).astype(int)))
            pic.thumbnail((280,145))
            canvas.paste(pic,(j*300+10+(280-pic.width)//2,k*180+55))
    canvas.save(out,quality=92)
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--model',required=True)
    ap.add_argument('--out',required=True,type=Path)
    a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
    opt=vision.ObjectDetectorOptions(base_options=BaseOptions(model_asset_path=a.model),score_threshold=.25,max_results=15)
    rows=[]
    with vision.ObjectDetector.create_from_options(opt) as detector:
        for r in records(True):
            if r['split'] not in ('test','extra'):continue
            image=Image.open('models/cc0/%s.jpg'%r['id'])
            detections,ms=detect(detector,image)
            chosen,group=subject_from_detection(detections)
            c=run(r,'--improved','--candidates')
            default=extract(c)
            rank=extract(run(r,'--network','app/src/main/assets/rank8.json'))
            proposed,reason=semantic_crop(c['candidates'],chosen,group,default)
            marked=extract(run(r,'--improved','--subject',','.join(map(str,chosen)))) if chosen is not None else default
            row={'id':r['id'],'category':r['category'],'split':r['split'],
                 'detector_ms':ms,'detections':detections,'subject':None if chosen is None else chosen.tolist(),
                 'mode':reason,'labels':','.join(d['label'] for d in group)}
            for key,box in [('context',default),('rank8',rank),('marked',marked),('semantic',proposed),('original',FULL)]:
                row[key]=box.tolist();row[key+'_iou']=float(iou(box,np.array(r['target'])));row[key+'_ret']=retention(box,np.array(r['subject']))
            rows.append(row)
    (a.out/'results.json').write_text(json.dumps(rows,indent=2))
    for split in ('test','extra'):
        group=[r for r in rows if r['split']==split]
        print(split,len(group),'objects selected',sum(r['subject'] is not None for r in group),'detector ms p50/p95',np.percentile([r['detector_ms'] for r in group],[50,95]).round(2))
        for key in ('original','context','rank8','marked','semantic'):
            print(key,'meanIoU',round(np.mean([r[key+'_iou'] for r in group]),4),'changes',sum(not np.allclose(r[key],FULL) for r in group),'cuts',sum(r[key+'_ret']<.999 for r in group))
        contact(group,a.out/f'{split}.jpg')
if __name__=='__main__':main()
