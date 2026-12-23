"""Independent human-annotated FCDB research-only comparison. No Flickr photos distributed."""
import argparse,hashlib,json,pathlib,tempfile,subprocess,time
import numpy as np
from PIL import Image
import torch
from torchvision.transforms.functional import to_tensor
from adacrop_eval import CropNet,box_from_prediction,area,retain,iou
from detector_eval import detect,subject_from_detection,vision,BaseOptions
def fit(box,k):
    c=(box[:2]+box[2:])/2
    w0,h0=box[2:]-box[:2]
    w=min(1.,k,max(w0,h0*k));h=w/k
    l=np.clip(c-[w/2,h/2],0,[1-w,1-h]);return np.r_[l,l+[w,h]]
def cli(img,ratio,*args):
    with tempfile.TemporaryDirectory() as d:
        p=pathlib.Path(d)
        img.convert('L').save(p/'in.png')
        subprocess.run(['target/release/frame-cli','--input',str(p/'in.png'),'--ratio',ratio,'--json',str(p/'out'),*args],check=True,stdout=subprocess.DEVNULL)
        return json.loads((p/'out').read_text())
def evaluated(image,gt,cropnet,detector):
    w,h=image.size;w0,h0=gt[2:]-gt[:2];r=w0/h0
    target=gt/np.array([w,h,w,h])
    k=r*h/w
    view=image.copy();view.thumbnail((320,320))
    # compensate for rounding of downscaled input, so output normalized crop matches target aspect exactly
    rw,rh=int(round(r*h/w*view.width/view.height*100000)),100000
    ratio=f"{rw}:{rh}"
    center=fit(np.array([0.,0.,1.,1.]),k)
    context=cli(view,ratio,'--improved','--candidates')
    rank8=cli(view,ratio,'--network','app/src/main/assets/rank8.json')
    c=np.array(context['proposals'][0]['rect']) if context['proposals'] else center
    rank=np.array(rank8['proposals'][0]['rect']) if rank8['proposals'] else center
    x=to_tensor(image.resize((224,224)))[None]
    ts=time.perf_counter();pred=cropnet(x)[0].numpy();net_ms=(time.perf_counter()-ts)*1000
    direct=fit(box_from_prediction(pred),k)
    detections,det_ms=detect(detector,image);sub,group=subject_from_detection(detections)
    # Only protect clearly selected subjects, not every high-contrast object. If
    # crop cannot fit subject at aspect, leave maximum fitting crop centered on subject.
    guarded=direct
    if sub is not None and retain(direct,sub)<.98:
        guarded=fit(np.r_[np.minimum(direct[:2],sub[:2]),np.maximum(direct[2:],sub[2:])],k)
    # Soft ensemble: combine crop network's localization with tested contextual baseline,
    # geometry-compliant average; then apply guard if a subject would be excluded.
    hybrid=fit((c+direct)/2,k)
    if sub is not None and retain(hybrid,sub)<.98:
        hybrid=fit(np.r_[np.minimum(hybrid[:2],sub[:2]),np.maximum(hybrid[2:],sub[2:])],k)
    methods={'center':center,'context':c,'rank8':rank,'direct':direct,'guarded':guarded,'hybrid':hybrid}
    return dict(target=target.tolist(),net_ms=net_ms,det_ms=det_ms,subject=None if sub is None else sub.tolist(),
                box={k:v.tolist() for k,v in methods.items()},iou={k:float(iou(target,v)) for k,v in methods.items()})
def main():
    p=argparse.ArgumentParser();p.add_argument('--sample',required=True,type=pathlib.Path)
    p.add_argument('--crop-model',required=True,type=pathlib.Path);p.add_argument('--detector',required=True)
    p.add_argument('--out',required=True,type=pathlib.Path);a=p.parse_args()
    torch.set_num_threads(2);torch.set_num_interop_threads(1)
    expected=json.load(open('models/manifest.json'))['research'][0]['sha256']
    assert hashlib.sha256(a.crop_model.read_bytes()).hexdigest()==expected
    assert set(torch.serialization.get_unsafe_globals_in_checkpoint(a.crop_model))=={'pathlib.WindowsPath'}
    with torch.serialization.safe_globals([(pathlib.PureWindowsPath,'pathlib.WindowsPath')]):
        chk=torch.load(a.crop_model,map_location='cpu',weights_only=True)
    assert chk['arch']=='mobilenet_v3_small'
    network=CropNet().eval()
    network.load_state_dict({k:v for k,v in chk['model_state_dict'].items() if not k.startswith('actor.')},strict=True)
    del chk
    opt=vision.ObjectDetectorOptions(base_options=BaseOptions(model_asset_path=a.detector),score_threshold=.25,max_results=15)
    rows=[]
    with torch.inference_mode(),vision.ObjectDetector.create_from_options(opt) as det:
        network(torch.zeros(1,3,224,224))
        for r in json.loads(a.sample.read_text()):
            image=Image.open(r['file']).convert('RGB')
            rows.append(dict(id=r['flickr_photo_id'],**evaluated(image,np.array(r['crop']),network,det)))
    a.out.parent.mkdir(exist_ok=True,parents=True);a.out.write_text(json.dumps(rows,indent=2))
    print('sample',len(rows))
    methods=list(rows[0]['iou'])
    for label,subset in [('all',rows),('crop needed', [r for r in rows if area(np.array(r['target']))<.75])]:
        if not subset:continue
        print(label,len(subset))
        for k in methods:
            print(k,'mean',round(np.mean([r['iou'][k] for r in subset]),4),'median',round(np.median([r['iou'][k] for r in subset]),4))
    print('MobileNet host ms P50/P95',np.percentile([r['net_ms'] for r in rows],[50,95]))
    print('Detector host ms P50/P95',np.percentile([r['det_ms'] for r in rows],[50,95]))
if __name__=='__main__':main()
