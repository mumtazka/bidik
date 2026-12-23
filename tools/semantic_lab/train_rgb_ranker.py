"""Research-only human-supervised RGB crop ranker.

Uses a frozen torchvision MobileNetV3-Small ImageNet encoder once per scene,
spatial pooling over candidate windows, and ridge regression (a bounded, basic
learned ranking baseline). FCDB train/validation/test IDs cannot overlap.
Do not distribute FCDB images, derived weights, or ship this research model
without resolving source data and pretrained-weight rights.
"""
import argparse,json,pathlib,time
import numpy as np
from PIL import Image
import torch
from torchvision.models import mobilenet_v3_small,MobileNet_V3_Small_Weights
from sklearn.linear_model import Ridge
from sklearn.preprocessing import StandardScaler
from sklearn.pipeline import make_pipeline
from sklearn.metrics import mean_squared_error
from torchvision.transforms.functional import to_tensor
def iou_many(boxes,target):
    a=np.maximum(0,boxes[:,2:]-boxes[:,:2]).prod(1)
    b=np.maximum(0,target[2:]-target[:2]).prod()
    s=np.maximum(0,np.minimum(boxes[:,2:],target[2:])-np.maximum(boxes[:,:2],target[:2])).prod(1)
    return s/(a+b-s)
def candidates(k):
    rows=[]
    maxw,maxh=min(1,k),min(1,1/k)
    for scale in (1,.95,.9,.85,.8,.75,.7,.65,.6,.55,.5,.4):
        w,h=maxw*scale,maxh*scale
        for u in (0,.25,.5,.75,1):
            for v in (0,.25,.5,.75,1):
                x,y=u*(1-w),v*(1-h)
                rows.append([x,y,x+w,y+h])
    arr=np.unique(np.round(rows,10),axis=0)
    assert np.all(arr>=0) and np.all(arr<=1)
    assert np.allclose((arr[:,2]-arr[:,0])/(arr[:,3]-arr[:,1]),k)
    return arr
def geometry(boxes):
    wh=boxes[:,2:]-boxes[:,:2]
    c=(boxes[:,2:]+boxes[:,:2])/2
    dx,dy=np.abs(c-.5).T
    w,h=wh.T
    return np.column_stack((boxes,c,wh,w*h,dx,dy,dx**2,dy**2,w**2,h**2,np.sqrt(w*h),dx*dy))
def regions(fmap,boxes):
    # Pool semantic activation inside, outside, and each quadrant with integral sums.
    H,W,C=fmap.shape
    integral=np.pad(fmap.cumsum(0).cumsum(1),((1,0),(1,0),(0,0)))
    def sums(b):
        b=np.rint(b*np.array([W,H,W,H])).astype(int)
        x,y,r,s=b.T
        r=np.maximum(x+1,r).clip(0,W);s=np.maximum(y+1,s).clip(0,H)
        a=np.maximum(1,(r-x)*(s-y))[:,None]
        return integral[s,r]-integral[y,r]-integral[s,x]+integral[y,x],a
    q,a=sums(boxes)
    global_avg=fmap.mean((0,1))
    inside=q/a
    outside=(integral[-1,-1]-q)/np.maximum(1,H*W-a)
    c=(boxes[:,:2]+boxes[:,2:])/2
    x,y,r,b=boxes.T;cx,cy=c.T
    parts=[]
    for sub in [np.column_stack([x,y,cx,cy]),np.column_stack([cx,y,r,cy]),np.column_stack([x,cy,cx,b]),np.column_stack([cx,cy,r,b])]:
        s,n=sums(sub);parts.append(s/n)
    # Difference-to-full reduces scene-level activation shifts.
    return np.column_stack([inside-global_avg,outside-global_avg,*[p-inside for p in parts]])
def features(net,im,b):
    x=to_tensor(im.resize((224,224)))
    x=(x-torch.tensor([.485,.456,.406])[:,None,None])/torch.tensor([.229,.224,.225])[:,None,None]
    ts=time.perf_counter()
    with torch.inference_mode():
        x=x[None]
        maps=[]
        for i,layer in enumerate(net.features):
            x=layer(x)
            if i in (3,8,11):
                # deterministic channel subsampling for small research head
                xg=x[:,::max(1,x.shape[1]//32)]
                xg=torch.nn.functional.interpolate(xg,size=(28,28),mode='bilinear',align_corners=False)
                maps.append(xg[0].permute(1,2,0).numpy())
            if i==11:break
    fmap=np.concatenate(maps,axis=2).astype(np.float32)
    result=np.column_stack((geometry(b),regions(fmap,b))).astype(np.float32)
    assert np.isfinite(result).all()
    return result,(time.perf_counter()-ts)*1000
def data(net,rows,viewport=False):
    result=[]
    for r in rows:
        im=Image.open(r['file']).convert('RGB')
        w,h=im.size
        g=np.array(r['crop'],float)/[w,h,w,h]
        ratio=(g[2]-g[0])/(g[3]-g[1])
        if viewport:
            # CameraX has already masked the selected viewport ratio before RGB inference.
            # Map the annotation through that same centered mask; out-of-view content is
            # represented by GT falling beyond 0..1 (not secretly supplied to the encoder).
            mw,mh=min(1.,ratio),min(1.,1/ratio)
            offset=np.array([(1-mw)/2,(1-mh)/2]);extent=np.array([mw,mh])
            region=np.r_[offset,offset+extent]
            im=im.crop(tuple(np.rint(region*[w,h,w,h]).astype(int)))
            g=(g-np.tile(offset,2))/np.tile(extent,2)
            ratio=1.
        b=candidates(ratio)
        F,ms=features(net,im,b)
        result.append((r['flickr_photo_id'],F,iou_many(b,g),b,ms))
    return result
def pick(model,x,b,geom=False,minimum_gain=0.):
    scores=model.predict(x[:,:17] if geom else x)
    idx=int(np.argmax(scores))
    closest=np.argmin(np.sum(np.abs(b-np.array([0.,0.,1.,1.])),axis=1))
    # For masked viewport, full frame is explicit. For arbitrary aspect the largest
    # fitting candidate nearest the center is the safe reference.
    area=np.prod(b[:,2:]-b[:,:2],axis=1)
    masks=np.flatnonzero(area>=area.max()-1e-6)
    center=int(masks[np.argmin(np.linalg.norm((b[masks,:2]+b[masks,2:])/2-.5,axis=1))])
    if scores[idx]-scores[center]<minimum_gain:return center
    return idx

def scores(model,data,geom=False,gain=0.):
    return np.array([y[pick(model,x,b,geom,gain)] for _,x,y,b,_ in data])

def best_model(train,val,geom=False):
    X=np.concatenate([x[:,:17] if geom else x for _,x,_,_,_ in train]);Y=np.concatenate([y for _,_,y,_,_ in train])
    vals=[];models=[]
    for alpha in (10.,100.,1000.):
        model=make_pipeline(StandardScaler(),Ridge(alpha=alpha))
        model.fit(X,Y)
        for gain in (0.,.015,.03,.05,.075):
            val_iou=scores(model,val,geom,gain).mean()
            vals.append((float(val_iou),alpha,gain));models.append(model)
    idx=int(np.argmax([v[0] for v in vals]))
    return models[idx],vals,vals[idx][2]

class MlpPredictor:
    """Small candidate ranker; no second vision pass for each crop."""
    def __init__(self,scaler,network):
        self.scaler=scaler
        self.network=network.eval()
    def predict(self,x):
        a=torch.from_numpy(self.scaler.transform(x).astype(np.float32))
        with torch.inference_mode():return self.network(a).flatten().numpy()

def fit_mlp(train,val):
    # Fixed architecture and hyperparameters before viewing test results.
    rng=np.random.default_rng(221226);torch.manual_seed(221226)
    xs=[];ys=[]
    for _,x,y,_,_ in train:
        # Pair sampling within each scene: keep high and low-ranked alternatives.
        a=rng.integers(0,len(y),size=128);b=rng.integers(0,len(y),size=128)
        good=np.where(y[a]>y[b],a,b);bad=np.where(y[a]>y[b],b,a)
        keep=(y[good]-y[bad])>.05
        if np.any(keep):
            xs.append(np.stack([x[good[keep]],x[bad[keep]]],axis=1))
            ys.append(np.stack([y[good[keep]],y[bad[keep]]],axis=1))
    X=np.concatenate(xs);Y=np.concatenate(ys).astype(np.float32)
    scaler=StandardScaler().fit(X.reshape(-1,X.shape[-1]))
    X=torch.from_numpy(scaler.transform(X.reshape(-1,X.shape[-1])).reshape(X.shape).astype(np.float32))
    Y=torch.from_numpy(Y)
    net=torch.nn.Sequential(torch.nn.Linear(X.shape[-1],24),torch.nn.ReLU(),torch.nn.Linear(24,1))
    opt=torch.optim.AdamW(net.parameters(),lr=8e-4,weight_decay=.015)
    best=None;records=[]
    import copy
    for epoch in range(1,16):
        net.train()
        for idx in torch.randperm(len(X)).split(512):
            score=net(X[idx]).squeeze(-1)
            truth=Y[idx]
            mse=torch.nn.functional.mse_loss(score,truth)
            pair=torch.nn.functional.softplus(-4*(score[:,0]-score[:,1])).mean()
            loss=mse+.10*pair
            opt.zero_grad();loss.backward();opt.step()
        if epoch in (3,6,9,12,15):
            model=MlpPredictor(scaler,copy.deepcopy(net))
            for gain in (0.,.015,.03,.05,.075):
                metric=float(scores(model,val,False,gain).mean())
                records.append((metric,epoch,gain))
                if best is None or metric>best[0]:best=(metric,model,gain)
    return best[1],records,best[2]

def export_research(net, model, out, gain):
    """Create developer-local model files, never APK assets/production weights."""
    import hashlib
    import onnx
    import onnxruntime as ort
    class Features(torch.nn.Module):
        def __init__(self, base):
            super().__init__()
            self.layers=base.features
        def forward(self,x):
            maps=[]
            for i,layer in enumerate(self.layers):
                x=layer(x)
                if i in (3,8,11):
                    xg=x[:,::max(1,x.shape[1]//32)]
                    maps.append(torch.nn.functional.interpolate(xg,size=(28,28),mode='bilinear',align_corners=False))
                if i==11:break
            return torch.cat(maps,1).permute(0,2,3,1).contiguous()
    out=pathlib.Path(out).resolve()
    # Explicitly block accidental inclusion in any app source assets.
    if 'assets' in out.parts or 'app' in out.parts:
        raise ValueError('research export must be outside app/assets')
    out.mkdir(exist_ok=True,parents=True)
    encoder=Features(net).eval()
    sample=torch.linspace(-1.,1.,steps=3*224*224).reshape(1,3,224,224)
    path=out/'encoder.onnx'
    torch.onnx.export(encoder,sample,path,input_names=['rgb'],output_names=['features'],opset_version=17,dynamo=False)
    onnx.checker.check_model(onnx.load(path))
    session=ort.InferenceSession(str(path),providers=['CPUExecutionProvider'])
    with torch.inference_mode(): expected=encoder(sample).numpy()
    actual=session.run(['features'],{'rgb':sample.numpy()})[0]
    assert expected.shape==(1,28,28,104)
    np.testing.assert_allclose(actual,expected,rtol=1e-3,atol=3e-4)
    # Fold StandardScaler mean and std into Ridge for the phone's tiny linear head.
    if isinstance(model,MlpPredictor):
        scaler=model.scaler
        w0=model.network[0].weight.detach().numpy()/scaler.scale_[None,:]
        b0=model.network[0].bias.detach().numpy()-w0@scaler.mean_
        w1=model.network[2].weight.detach().numpy().reshape(-1)
        b1=float(model.network[2].bias.detach().numpy()[0])
        assert w0.shape==(24,641)
        head=dict(schema=2,hidden=24,weights=w0.reshape(-1).tolist(),hidden_bias=b0.tolist(),output_weights=w1.tolist(),bias=b1)
    else:
        scaler=model.named_steps['standardscaler']
        ridge=model.named_steps['ridge']
        w=ridge.coef_/scaler.scale_
        bias=float(ridge.intercept_-np.dot(w,scaler.mean_))
        assert len(w)==641 and np.isfinite(w).all()
        head=dict(schema=1,weights=w.tolist(),bias=bias)
    head.update(channels=104,size=28,encoder_sha256=hashlib.sha256(path.read_bytes()).hexdigest(),minimum_gain=gain,use='research-only FCDB training data; do not distribute')
    (out/'rank-head.json').write_text(json.dumps(head))
    print('local export verified against PyTorch:',path,flush=True)

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--train',type=pathlib.Path,required=True);p.add_argument('--test',type=pathlib.Path,required=True)
    p.add_argument('--out',type=pathlib.Path,required=True);p.add_argument('--export-dir',type=pathlib.Path);p.add_argument('--viewport',action='store_true');p.add_argument('--compare-mlp',action='store_true');a=p.parse_args()
    torch.set_num_threads(2);torch.set_num_interop_threads(1)
    train=json.loads(a.train.read_text());test=json.loads(a.test.read_text())
    assert not ({r['flickr_photo_id'] for r in train}&{r['flickr_photo_id'] for r in test})
    assert len(train)>=50 and len(test)>=30
    # Split by photo ID before generating candidates, no leakage from crop pairs.
    rng=np.random.default_rng(231226);idx=rng.permutation(len(train))
    val=[train[i] for i in idx[:max(15,len(train)//5)]]
    train=[train[i] for i in idx[max(15,len(train)//5):]]
    net=mobilenet_v3_small(weights=MobileNet_V3_Small_Weights.DEFAULT).eval()
    print('extracting',len(train),len(val),len(test),flush=True)
    tr,va,te=[data(net,rs,a.viewport) for rs in (train,val,test)]
    print('candidate count',sum(len(x) for _,x,_,_,_ in tr),'features',tr[0][1].shape[1],flush=True)
    geom,gval,ggain=best_model(tr,va,True);rgb,rval,rgain=best_model(tr,va,False)
    print('geometry val',gval,'RGB val',rval,flush=True)
    selected=rgb;sgain=rgain;selected_name='ridge';mlp=None;mval=[];mgain=0.
    if a.compare_mlp:
        mlp,mval,mgain=fit_mlp(tr,va)
        print('MLP val',mval,flush=True)
        if max(v[0] for v in mval)>max(v[0] for v in rval):
            selected=mlp;sgain=mgain;selected_name='mlp'
    print('Selected by validation:',selected_name,sgain,flush=True)
    result={'train':len(tr),'validation':len(va),'test':len(te),'geometry_val':gval,'rgb_val':rval,'geometry_gain':ggain,'rgb_gain':rgain,'mlp_val':mval,'mlp_gain':mgain,'selected':selected_name,'selected_gain':sgain,'viewport':a.viewport,'rows':[]}
    for i,x,y,b,ms in te:
        gidx=pick(geom,x,b,True,ggain);ridx=pick(rgb,x,b,False,rgain)
        start=time.perf_counter();sidx=pick(selected,x,b,False,sgain);head_ms=(time.perf_counter()-start)*1000
        row=dict(id=i,geometry=float(y[gidx]),rgb=float(y[ridx]),selected=float(y[sidx]),oracle=float(np.max(y)),geometry_box=b[gidx].tolist(),rgb_box=b[ridx].tolist(),selected_box=b[sidx].tolist(),ms=ms,head_ms=head_ms)
        if mlp is not None:row['mlp']=float(y[pick(mlp,x,b,False,mgain)])
        result['rows'].append(row)
    for name in ('geometry','rgb','selected','oracle')+(('mlp',) if mlp is not None else ()):
        print(name,round(np.mean([r[name] for r in result['rows']]),4),flush=True)
    print('host features p50/p95',np.percentile([r['ms'] for r in result['rows']],[50,95]),flush=True)
    a.out.parent.mkdir(exist_ok=True,parents=True);a.out.write_text(json.dumps(result,indent=2))
    if a.export_dir:export_research(net,selected,a.export_dir,sgain)
if __name__=='__main__':main()
