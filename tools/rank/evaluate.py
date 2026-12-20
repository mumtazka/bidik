"""Compare five uncued methods. Measure assisted retention separately."""
from prepare import *
import csv,sys
from PIL import ImageDraw,ImageFont
from itertools import combinations
out=Path(sys.argv[1]);out.mkdir(exist_ok=True,parents=True)
blind=out/'blind';blind.mkdir(exist_ok=True)
(blind/'index.html').write_bytes(Path(__file__).with_name('blind.html').read_bytes())
model='app/src/main/assets/rank8.json'
font=ImageFont.truetype('DejaVuSans.ttf',18)
small=ImageFont.truetype('DejaVuSans.ttf',15)
canvas=Image.new('RGB',(1530,110+12*226),'#101616')
g=ImageDraw.Draw(canvas)
g.text((21,19),'BIDIK   /   1.1.0       •       12 FOTO UJI       /       TANPA KOTAK SUBJEK',fill='#c6fa86',font=font)
methods=['A   Asli','B   Tengah 80%','C   Versi 1.0','D   Konteks 1.1','E   Rank8 riset']
for j,m in enumerate(methods):g.text((25+j*300,68),m,font=font)
rows=[];pairs=[]
for k,r in enumerate(r for r in records(True) if r['split']==('extra' if '--extra' in sys.argv else 'test')):
    image=Image.open('models/cc0/%s.jpg'%r['id'])
    s=np.array(r['subject'])
    full=np.array([0,0,1,1])
    results=[];pictures=[]
    y=105+k*226
    g.line((22,y-7,1508,y-7),fill='#3a4642')
    g.text((24,y),f'{k+1:02}    {r["category"]}',font=small,fill='#c6fa86')
    for j,args in enumerate([[],[],[],['--improved'],['--network',model]]):
        p=run(r,*args,'--candidates')
        boxes=[np.array(t['rect']) for t in p['proposals']] or [full]
        if j<2:boxes=[full if j==0 else np.array([.1,.1,.9,.9])]
        a=boxes[0];w,h=a[2:]-a[:2]
        def retention(a):
            return np.maximum(0,np.minimum(s[2:],a[2:])-np.maximum(s[:2],a[:2])).prod()/np.prod(s[2:]-s[:2])
        assisted=''
        if j>=2:
            guard=run(r,*args,'--subject',','.join(map(str,s)))['proposals']
            if guard:assisted=min(retention(np.array(t['rect'])) for t in guard)
        rect=np.rint(a*[*image.size,*image.size]).astype(int)
        pic=image.crop(tuple(rect))
        pic.thumbnail((280,171))
        tile=Image.new('RGB',(280,171),'#090d0c');tile.paste(pic,((280-pic.width)//2,(171-pic.height)//2))
        canvas.paste(tile,(24+j*300,y+26))
        pictures.append(tile)
        g.text((24+j*300,y+199),'Area %.0f%%     Subjek %.0f%%'%(w*h*100,retention(a)*100),font=small,fill='#cbd5d1')
        luma=np.asarray(pic.convert('L'),dtype=float)
        dx,dy=np.gradient(luma)
        energy=np.hypot(dx,dy)+1e-8
        gy,gx=np.indices(luma.shape);gx=(gx+.5)/pic.width;gy=(gy+.5)/pic.height
        mx,my=[np.average(z,weights=energy) for z in (gx,gy)]
        rim=(gx<.05)|(gx>.95)|(gy<.05)|(gy>.95)
        quiet=np.mean([t.mean()<energy.mean()*.4 for strip in np.array_split(energy,4) for t in np.array_split(strip,4,axis=1)])
        div=[1-iou(u,v) for u,v in combinations(boxes,2)]
        rows.append(dict(id=r['id'],category=r['category'],method='ABCDE'[j],iou=iou(a,np.array(r['target'])),retention=retention(a),area=w*h,top_margin=(s[1]-a[1])/h,bottom_margin=(a[3]-s[3])/h,imbalance=np.hypot(mx-.5,my-.5),rim_energy=energy[rim].sum()/energy.sum(),quiet=quiet,count=len(boxes),diversity=np.mean(div) if div else '',unchanged=int(np.allclose(a,full)),assisted_min=assisted,rect=' '.join(map(str,a))))
    for j in range(4):pairs.append((r['id'],r['category'],j,pictures[j],pictures[4]))
canvas.save(out/'comparison.jpg',quality=94)
with open(out/'scores.csv','w') as f:
    w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
rng=np.random.default_rng(110);rng.shuffle(pairs)
with open(out/'private-key.csv','w') as f,open(blind/'votes.csv','w') as v:
    w=csv.writer(f);w.writerow(['id','scene','category','candidate','baseline'])
    t=csv.writer(v);t.writerow(['id','rater','vote'])
    for n,(i,c,j,a,b) in enumerate(pairs):
        swap=rng.random()<.5
        for side,tile in zip('AB',[b,a] if swap else [a,b]):tile.save(blind/f'{n}-{side}.png')
        w.writerow([n,i,c,'A' if swap else 'B','ABCD'[j]]);t.writerow([n,'',''])
for m in 'ABCDE':
    group=[r for r in rows if r['method']==m]
    print(m,*(f'{k}={np.mean([r[k] for r in group]):.4f}' for k in ('iou','retention','area','imbalance','rim_energy','quiet','count','unchanged')), 'cut',sum(r['retention']<.999 for r in group))
