from prepare import *
import itertools
net='app/src/main/assets/rank8.json'
manifest=json.load(open('models/manifest.json'))['rank8']
assert hashlib.sha256(Path(net).read_bytes()).hexdigest()==manifest['sha256']
assert hashlib.sha256(Path('models/photos.json').read_bytes()).hexdigest()==manifest['dataset_sha256']
w=np.array(json.load(open(net))['weights'],dtype='f')
assert w.shape==(128,) and np.isfinite(w).all()
errors=[];n=0
for r in records():
    a=run(r,'--candidates','--network',net)
    assert a['engine']=='rank8' and 1<=len(a['candidates'])<=128
    x=np.asarray([c['x'] for c in a['candidates']],dtype='f')
    ref=np.tanh(x@w[:112].reshape(8,14).T+w[112:120])@w[120:]
    scores=np.array([c['score'] for c in a['candidates']])
    errors.append(abs(ref-scores).max());n+=len(ref)
    assert abs(ref-scores).max()<1e-4
    for u,v in itertools.combinations(a['proposals'],2):assert iou(np.array(u['rect']),np.array(v['rect']))<.800001
    if r['subject']:
        for args in [['--improved'],['--network',net]]:
            ps=run(r,*args,'--subject',','.join(map(str,r['subject'])))['proposals']
            assert ps
            for p in ps:
                x,y,u,v=p['rect'];l,t,rr,bb=r['subject']
                assert x<=l and y<=t and u>=rr and v>=bb
print('PASS',len(errors),'scenes',n,'candidates, max score error vs NumPy',max(errors))
