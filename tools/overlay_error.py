"""Compare four ordered corners marked on the same planar chart and projected lock.
JSON rows have chart and overlay arrays, each four [x,y] pairs in preview pixels."""
import json,sys,math,statistics
def errors(rows):
    if not rows:raise ValueError('no frames')
    out=[]
    for row in rows:
        a,b=row['chart'],row['overlay']
        if len(a)!=4 or len(b)!=4 or not all(len(p)==2 and all(map(math.isfinite,p)) for p in a+b):raise ValueError('four finite corners')
        out.extend(math.dist(x,y) for x,y in zip(a,b))
    return dict(n=len(out),median_px=statistics.median(out),p95_px=sorted(out)[math.ceil(.95*len(out))-1],max_px=max(out))
if __name__=='__main__':print(json.dumps(errors(json.load(open(sys.argv[1])))))
