"""Aggregate per-scene motion experiments, without treating repeats as different images."""
from pathlib import Path
import csv,math,statistics,sys
d=Path(sys.argv[1])
def stats(method,rows,error='corner_error_px'):
    controls={'flat','cut','occlusion'}
    positive=[r for r in rows if r['scenario'] not in controls]
    errors=sorted(float(r[error]) for r in positive if r[error])
    drift=[float(r['drift_10px']) for r in positive if r.get('drift_10px')]
    recovery=[float(r['recovery_ms']) for r in rows if r['scenario']=='occlusion' and r.get('reacquired')=='true']
    print(method,len(errors),'/',len(positive),'max-corner px median, p95',statistics.median(errors),errors[math.ceil(.95*len(errors))-1],
          'false positives',sum(bool(r[error]) for r in rows if r['scenario'] in controls),
          'max p95 ms',max(float(r['p95_ms']) for r in rows),
          'max drift px',max(drift,default=None),'after obstruction',len(recovery),'median ms',statistics.median(recovery) if recovery else None)
for m in ('before','after'):
    stats(m,[r for f in sorted(d.glob(m+'-[0-9]*.csv')) for r in csv.DictReader(f.open())])
    stats(m+' loaded',list(csv.DictReader((d/(m+'-loaded.csv')).open())))
for m in ('similarity','affine'):
    stats('LK '+m,[r for r in csv.DictReader((d/'lk.csv').open()) if r['method']==m],'max_corner_px')
