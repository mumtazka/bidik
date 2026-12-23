"""Actual Kotlin sampler and head + ORT RGB features + V2 native crop baseline.
Research-only FCDB annotations. No photos or model weights are distributed.
"""
import argparse,json,subprocess,time,pathlib,struct
import numpy as np
from PIL import Image
import onnxruntime as ort

def area(b):return float(np.maximum(0,b[2:]-b[:2]).prod())
def iou(a,b):
 i=area(np.r_[np.maximum(a[:2],b[:2]),np.minimum(a[2:],b[2:])])
 return i/max(area(a)+area(b)-i,1e-8)
def remap(b,r):return r[[0,1,0,1]]+np.asarray(b)*np.tile(r[2:]-r[:2],2)
def yuv_files(rgb,p):
 h,w=rgb.shape[:2];r,g,b=rgb.astype(np.float64).transpose(2,0,1)
 y=np.clip(np.rint(16+.257*r+.504*g+.098*b),0,255).astype(np.uint8)
 u=np.clip(np.rint(128-.148*r-.291*g+.439*b),0,255)
 v=np.clip(np.rint(128+.439*r-.368*g-.071*b),0,255)
 yrow=(w+7)//8*8;cw=(w+1)//2;ch=(h+1)//2;uvrow=(cw+7)//8*8
 yy=np.pad(y,((0,0),(0,yrow-w)))
 yy.tofile(str(p)+'-y')
 for plane,n in [(u,'u'),(v,'v')]:
  padded=np.pad(plane,((0,h%2),(0,w%2)),mode='edge')
  sub=np.rint(padded.reshape(ch,2,cw,2).mean((1,3))).astype(np.uint8)
  np.pad(sub,((0,0),(0,uvrow-cw))).tofile(str(p)+'-'+n)
 return y,yrow,uvrow
def main():
 a=argparse.ArgumentParser()
 a.add_argument('--sample',required=True,type=pathlib.Path);a.add_argument('--model',required=True,type=pathlib.Path)
 a.add_argument('--out',required=True,type=pathlib.Path);a.add_argument('--java',required=True);a.add_argument('--classpath',required=True)
 a.add_argument('--rust-cli',default='target/release/frame-cli');a=a.parse_args()
 a.out.mkdir(parents=True,exist_ok=True)
 rows=[];sample_lines=[]
 for row in json.load(open(a.sample)):
  img=Image.open(row['file']).convert('RGB');w,h=img.size;target=np.array(row['crop'])/[w,h,w,h]
  ratio=(target[2]-target[0])/(target[3]-target[1]);mw=min(1,ratio);mh=min(1,1/ratio);region=np.r_[[(1-mw)/2,(1-mh)/2],[(1+mw)/2,(1+mh)/2]]
  img=img.crop(tuple(np.rint(region*[w,h,w,h]).astype(int)));img.thumbnail((320,320))
  w,h=img.size;id=row['flickr_photo_id'];p=a.out/str(id)
  y,yrow,uvrow=yuv_files(np.asarray(img),p)
  Image.fromarray(y).save(str(p)+'.png')
  rec={'id':id,'w':w,'h':h,'target':target.tolist(),'viewport':region.tolist(),'center_iou':iou(region,target)}
  args=[a.rust_cli,'--input',str(p)+'.png','--ratio',f'{w}:{h}','--compose','3.5','--json',str(p)+'.json']
  for key,extra in [('compose',[]),('face_guard',['--faces','app/src/vision/assets/face.bin'])]:
   subprocess.run(args+extra,check=True,stdout=subprocess.DEVNULL)
   r=json.load(open(str(p)+'.json'));rec[key+'_iou']=iou(remap(r['views'][0],region),target);rec[key+'_ms']=r['compute_us']/1000
   if key=='face_guard':rec['faces']=r['protected']
  faces=np.array(rec['faces'])
  subject=None
  if len(faces):
   subject=np.r_[np.maximum(0,faces[:,:2].min(0)-[.035,.045]),np.minimum(1,faces[:,2:].max(0)+[.035,.045])]
  rec['subject']=None if subject is None else subject.tolist()
  s='' if subject is None else ','.join(map(str,subject))
  sample_lines.append('\t'.join(map(str,[id,w,h,yrow,uvrow,str(p)+'-y',str(p)+'-u',str(p)+'-v',str(p)+'.rgb',s])))
  rows.append(rec)
 (a.out/'sample.tsv').write_text('\n'.join(sample_lines)+'\n')
 java=[a.java,'-XX:ActiveProcessorCount=2','-cp',a.classpath,'dev.bidik.camera.ViewportCoachCliKt']
 result=subprocess.check_output(java+['sample',str(a.out/'sample.tsv')],text=True)
 assert len(result.splitlines())==len(rows)
 for line,r in zip(result.splitlines(),rows):
  id,ms,cms,*b=line.split('\t');assert int(id)==r['id']
  r['sampler_ms']=float(ms);r['color_ms']=float(cms);r['color_iou']=iou(remap(list(map(float,b)),np.array(r['viewport'])),np.array(r['target']))
 # Restrict threads to approximate the phone runtime.
 options=ort.SessionOptions();options.intra_op_num_threads=2;options.inter_op_num_threads=1
 session=ort.InferenceSession(str(a.model/'encoder.onnx'),sess_options=options,providers=['CPUExecutionProvider'])
 session.run(['features'],{'rgb':np.zeros((1,3,224,224),dtype=np.float32)})
 rank_lines=[]
 for r in rows:
  p=a.out/str(r['id']);pixels=np.fromfile(str(p)+'.rgb',np.uint8).reshape(r['h'],r['w'],3)
  start=time.perf_counter()
  image=np.asarray(Image.fromarray(pixels).resize((224,224),Image.Resampling.BILINEAR),np.float32)/255
  x=((image-np.array([.485,.456,.406],np.float32))/np.array([.229,.224,.225],np.float32)).transpose(2,0,1)[None]
  f=session.run(['features'],{'rgb':x.astype(np.float32)})[0]
  assert f.shape==(1,28,28,104) and np.isfinite(f).all()
  r['encoder_ms']=(time.perf_counter()-start)*1000
  f.astype('<f4').tofile(str(p)+'.features')
  s='' if r['subject'] is None else ','.join(map(str,r['subject']))
  rank_lines.append(f"{r['id']}\t{p}.features\t{s}")
 head=json.load(open(a.model/'rank-head.json'))
 with (a.out/'head.bin').open('wb') as f:
  f.write(struct.pack('<idd',head.get('hidden',0),head['bias'],head.get('minimum_gain',0)))
  for key in ('weights','hidden_bias','output_weights'):
   if key in head:np.array(head[key],dtype='<f8').tofile(f)
 (a.out/'rank.tsv').write_text('\n'.join(rank_lines)+'\n')
 result=subprocess.check_output(java+['rank',str(a.out/'rank.tsv'),str(a.out/'head.bin')],text=True)
 assert len(result.splitlines())==len(rows)
 for line,r in zip(result.splitlines(),rows):
  id,ms,*b=line.split('\t');assert int(id)==r['id']
  box=remap(list(map(float,b)),np.array(r['viewport']))
  r['model_iou']=iou(box,np.array(r['target']));r['head_ms']=float(ms);r['model_box']=box.tolist()
  r['host_total_ms']=r['sampler_ms']+r['face_guard_ms']+r['encoder_ms']+r['head_ms']
 (a.out/'results.json').write_text(json.dumps(rows,indent=2))
 print('sample',len(rows))
 for k in ('compose','face_guard','center','color','model'):
  print(k,'IoU',round(float(np.mean([r[k+'_iou'] for r in rows])),4))
 for k in ('sampler','face_guard','encoder','head','host_total'):
  print(k,'host P50, P95 ms',np.percentile([r[k+'_ms'] for r in rows],[50,95]).round(2))
if __name__=='__main__':main()
