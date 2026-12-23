"""Research-only evaluation of published LiveCompose MobileNetV3 student.
No weight file bundled; research dataset terms/derivative rights need clearance.
Load tensor checkpoint with weights-only unpickler. Never execute repository code.
Architecture and input/output contract documented at
https://huggingface.co/LiveCompose/Adacrop-MNV3-Distilled/blob/d314be25e3d52b2225fa83d9cdf92b8730077bef/common.py
"""
import argparse,hashlib,json,pathlib,sys,time
from PIL import Image,ImageDraw
import numpy as np
import torch
from torch import nn
from torchvision import models
from torchvision.transforms.functional import to_tensor
sys.path.insert(0,str(pathlib.Path(__file__).parent.parent/'rank'))
from prepare import records,iou
FULL=np.array([0.,0.,1.,1.])
def area(b):return float(np.prod(np.maximum(b[2:]-b[:2],0)))
def retain(a,b):return area(np.r_[np.maximum(a[:2],b[:2]),np.minimum(a[2:],b[2:])])/max(area(b),1e-9)
class CropNet(nn.Module):
    def __init__(self):
        super().__init__()
        net=models.mobilenet_v3_small(weights=None)
        self.features=net.features
        self.avgpool=net.avgpool
        self.bbox_head=nn.Sequential(nn.Linear(net.classifier[0].in_features,256),nn.ReLU(),nn.Dropout(.1),nn.Linear(256,4))
    def forward(self,img):
        return self.bbox_head(self.avgpool(self.features(img)).flatten(1)).sigmoid()
def box_from_prediction(pred):
    return np.clip(np.r_[pred[:2]-pred[2:]/2,pred[:2]+pred[2:]/2],0,1)
def fit_aspect(b,ratio_norm=1.0):
    # Expand the learned crop to the selected aspect, not distort or truncate it.
    c=(b[:2]+b[2:])/2;w,h=b[2:]-b[:2]
    w,h=max(w,h*ratio_norm),max(h,w/ratio_norm)
    if w>1 or h>1:
        return FULL.copy()  # selected aspect here equals source, so FULL always fits.
    l=np.clip(c-[w/2,h/2],0,[1-w,1-h])
    return np.r_[l,l+[w,h]]
def guard(box,sub):
    if sub is None:return box
    # Reject an aggressive proposal when a visually dominant detected subject is cut.
    s=np.array(sub)
    u=np.r_[np.minimum(box[:2],s[:2]),np.maximum(box[2:],s[2:])]
    return fit_aspect(u) if retain(box,s)<.98 else box
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--model',required=True,type=pathlib.Path)
    ap.add_argument('--previous',required=True,type=pathlib.Path)
    ap.add_argument('--out',required=True,type=pathlib.Path); a=ap.parse_args()
    blob=a.model.read_bytes()
    assert hashlib.sha256(blob).hexdigest()=='f8754f42dba8ec738701aaca6893803bd8ebb6ce212f75e42da8e6186c54ebb1'
    torch.set_num_threads(2);torch.set_num_interop_threads(1)
    # Metadata contains inert WindowsPath from authors' training workstation; map
    # exactly that name to pure path data. No unrestricted pickle execution.
    assert set(torch.serialization.get_unsafe_globals_in_checkpoint(a.model))=={'pathlib.WindowsPath'}
    with torch.serialization.safe_globals([(pathlib.PureWindowsPath,'pathlib.WindowsPath')]):
        checkpoint=torch.load(a.model,map_location='cpu',weights_only=True)
    assert checkpoint['arch']=='mobilenet_v3_small'
    network=CropNet().eval()
    state={k:v for k,v in checkpoint['model_state_dict'].items() if not k.startswith('actor.')}
    network.load_state_dict(state,strict=True)
    print('crop params',sum(p.numel() for p in network.parameters()))
    del checkpoint,blob,state
    previous={r['id']:r for r in json.loads(a.previous.read_text())}
    results=[]
    with torch.inference_mode():
        network(torch.zeros(1,3,224,224))
        for r in records(True):
            if r['id'] not in previous:continue
            image=Image.open('models/cc0/%s.jpg'%r['id']).convert('RGB')
            x=to_tensor(image.resize((224,224)))[None]
            ts=time.perf_counter(); pred=network(x)[0].numpy(); elapsed=(time.perf_counter()-ts)*1e3
            raw=box_from_prediction(pred);fit=fit_aspect(raw)
            p=previous[r['id']];hybrid=guard(fit,p['subject'])
            p['adacrop_ms']=elapsed
            for name,box in [('raw',raw),('fit',fit),('guarded',hybrid)]:
                p[name]=box.tolist();p[name+'_iou']=float(iou(box,np.array(r['target'])));p[name+'_ret']=retain(box,np.array(r['subject']))
            results.append(p)
    a.out.mkdir(exist_ok=True,parents=True)
    (a.out/'results.json').write_text(json.dumps(results,indent=2))
    for split in ('test','extra'):
        rows=[r for r in results if r['split']==split]
        print(split,'crop net latency p50/p95',np.percentile([r['adacrop_ms'] for r in rows],[50,95]).round(2))
        for key in ('original','context','rank8','semantic','raw','fit','guarded'):
            print(key,round(np.mean([r[key+'_iou'] for r in rows]),4),'changes',sum(not np.allclose(r[key],FULL) for r in rows),'cuts',sum(r[key+'_ret']<.999 for r in rows))
        canvas=Image.new('RGB',(1250,len(rows)*175+50),'#141820');d=ImageDraw.Draw(canvas)
        keys=['original','context','rank8','fit','guarded']
        for j,k in enumerate(keys):d.text((j*250+8,10),k,fill='white')
        for i,r in enumerate(rows):
            im=Image.open('models/cc0/%s.jpg'%r['id'])
            for j,k in enumerate(keys):
                box=np.array(r[k]);pic=im.crop(tuple(np.rint(box*[*im.size,*im.size]).astype(int)))
                pic.thumbnail((230,135))
                d.text((j*250+8,35+i*175),f"{r['id']} {r['category']}" if j==0 else f"{area(box)*100:.0f}% crop / {r[k+'_ret']*100:.0f}% retained",fill='white')
                canvas.paste(pic,(j*250+8+(230-pic.width)//2,55+i*175))
        canvas.save(a.out/f'{split}.jpg',quality=92)
if __name__=='__main__':main()
