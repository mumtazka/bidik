"""Reference LK + forward/backward + RANSAC. Run tools/profile.sh first."""
import cv2 as cv,numpy as np,time,csv,sys
cv.setNumThreads(1)
cv.setRNGSeed(12)
xy=np.float32([[0,0,1],[320,0,1],[320,240,1],[0,240,1]])
def track(f,g,fit):
    p=cv.goodFeaturesToTrack(f,120,.01,9)
    if p is None or len(p)<15:return
    cfg=dict(winSize=(15,15),maxLevel=2,minEigThreshold=0.00001)
    q,ok,_=cv.calcOpticalFlowPyrLK(f,g,p,None,**cfg)
    r,test,_=cv.calcOpticalFlowPyrLK(g,f,q,None,**cfg)
    idx=(ok & test).ravel().astype(bool)&(np.linalg.norm(p-r,axis=2).ravel()<1.42)
    if idx.sum()<max(15,len(p)/3):return
    m,inliers=fit(p[idx],q[idx],method=cv.RANSAC,ransacReprojThreshold=2)
    if m is None or inliers.sum()<max(15,.6*idx.sum()):return
    # Same target and NCC threshold as native. OpenCV uses its own rounding at half-pixels.
    warped=cv.warpAffine(g,m,(320,240),flags=cv.INTER_NEAREST|cv.WARP_INVERSE_MAP)
    a,b=(im[48:192:4,64:256:4].astype(float) for im in (f,warped))
    if a.std()*b.std()>6 and np.corrcoef(a.ravel(),b.ravel())[0,1]>.68:return m
out=csv.writer(sys.stdout)
out.writerow(['scene','method','scenario','max_corner_px','median_ms','p95_ms'])
for i in ([int(sys.argv[1])] if len(sys.argv)>1 else (66,805,809,818,824)):
    src=np.fromfile(f'target/{i}.y',np.uint8).reshape(240,320)
    for name,a,b,x,y in [('still',1,0,0,0),('translation',1,0,5,-3),('rotation',1,.035,4,-5),('zoom',1.04,0,-6,-5),('fast',1,0,21,-12),('occlusion',1,0,0,0),('dark',1,0,4,-2),('combined',1.025,.035,14,-10),('blur',1,0,4,-2),('flat',1,0,0,0),('cut',1,0,0,0)]:
        truth=np.float32([[a,-b,x],[b,a,y]])
        f=src.copy()
        g=cv.warpAffine(src,truth,(320,240),flags=cv.INTER_NEAREST)
        if name=='dark':f//=4;g//=4
        if name=='blur':g=cv.blur(g,(5,1))
        if name=='occlusion':g[:,60:260]=100
        if name=='flat':g.fill(120);f.fill(120)
        if name=='cut':g=src[::-1,::-1].copy()
        for method,fit in [('similarity',cv.estimateAffinePartial2D),('affine',cv.estimateAffine2D)]:
            times=[]
            for _ in range(30):
                t=time.perf_counter_ns()
                m=track(f,g,fit)
                times.append((time.perf_counter_ns()-t)/1e6)
            error=None if m is None else np.linalg.norm(xy@(m-truth).T,axis=1).max()
            out.writerow([i,method,name,error,np.median(times),sorted(times)[28]])
