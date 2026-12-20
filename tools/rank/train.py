"""Scene-balanced RankNet, deterministic CPU, no external weights."""
from prepare import *
rng=np.random.default_rng(110)
rows=records()
db=np.load('target/scenes.npz')
def pairs(r):
    a=db[str(r['id'])]
    i,j=np.where(a[:,None,-1]-a[None,:,-1]>0.09)
    k=rng.choice(len(i),64)
    return a[i[k],:-1],a[j[k],:-1]
a,b=map(np.vstack,zip(*(pairs(r) for r in rows if r['split']=='train')))
x=np.vstack([a,b])
mu=x.mean(0);std=np.maximum(x.std(0),0.08)
x=(x-mu)/std
w=rng.normal(0,0.2,(8,14));bias=np.zeros(8);v=rng.normal(0,0.1,8)
params=[w,bias,v]
m=[np.zeros_like(k) for k in params];s=[k.copy() for k in m]
best=-1
for t in range(1,501):
    h=np.tanh(x@w.T+bias)
    gap=np.subtract(*np.split(h@v,2))
    g=-1/(1+np.exp(gap))/len(gap)
    dy=np.r_[g,-g]
    dh=dy[:,None]*v*(1-h*h)
    for i,(p,d) in enumerate(zip(params,[dh.T@x,dh.sum(0),dy@h])):
        d+=0.001*p
        m[i]=0.9*m[i]+0.1*d;s[i]=0.999*s[i]+0.001*d*d
        p-=0.012*m[i]/(1-0.9**t)/(np.sqrt(s[i]/(1-0.999**t))+1e-8)
    if t%10==0:
        scores=[]
        for r in rows:
            if r['split']=='validation':
                z=db[str(r['id'])]
                scores.append(z[np.argmax(np.tanh((z[:,:14]-mu)/std@w.T+bias)@v),-1])
        if np.mean(scores)>best:
            best=np.mean(scores)
            obj=dict(schema=2,epoch=t,weights=np.r_[(w/std).ravel(),bias-w@(mu/std),v].astype('f').tolist())
# Constant inputs have no training signal. Freeze them to zero for subject-assisted use.
for j in np.flatnonzero(x.std(0)<1e-10):
    for i in range(8):
        obj["weights"][112+i]+=obj["weights"][14*i+j]*mu[j]
        obj["weights"][14*i+j]=0.0
print('validation mean IoU',best,'epoch',obj['epoch'])
assert max(map(abs,obj['weights']))<100
Path('target/ranker.json').write_text(json.dumps(obj,separators=(',',':')))
