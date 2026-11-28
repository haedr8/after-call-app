import numpy as np, cv2
from core import feat
w=np.load('w.npz'); W1,b1,W2,b2=w['W1'],w['b1'],w['W2'],w['b2']
def classify(f):
    h=np.maximum(f@W1+b1,0); z=h@W2+b2; z-=z.max(); p=np.exp(z); p/=p.sum()
    k=int(p.argmax()); return k,float(p[k])
def binarize(g,win,C):
    g=g.astype(np.float32); H,W=g.shape
    ii=np.pad(g,((1,0),(1,0))).cumsum(0).cumsum(1)
    r=win//2
    ys=np.arange(H);xs=np.arange(W)
    y0=np.clip(ys-r,0,H);y1=np.clip(ys+r+1,0,H);x0=np.clip(xs-r,0,W);x1=np.clip(xs+r+1,0,W)
    s=ii[y1][:,x1]-ii[y0][:,x1]-ii[y1][:,x0]+ii[y0][:,x0]
    n=((y1-y0)[:,None]*(x1-x0)[None,:])
    return (g<s/n-C).astype(np.uint8)
def dilate3(m):
    H,W=m.shape; p=np.pad(m,1); o=np.zeros_like(m)
    for dy in range(3):
        for dx in range(3): o|=p[dy:dy+H,dx:dx+W]
    return o
def trim(sub):
    cols=np.where(sub.sum(0)>0)[0]
    if len(cols)==0: return None,0
    return sub[:,cols[0]:cols[-1]+1],int(cols[0])
SPLIT_PEN=0.5
REJ_OK=False
def split(mk,ox=0,depth=0):
    h,w=mk.shape
    if w<=1.15*h or w<8: return [(ox,mk)]
    cs=mk.sum(0).astype(np.float32); cmax=cs.max()
    out=[]; start=0
    while w-start>1.15*h and len(out)<8:
        best=None
        lo=start+max(2,int(0.2*h)); hi=min(w-2,start+int(1.05*h))
        for c in range(lo,hi+1):
            sub,off=trim(mk[:,start:c])
            if sub is None: continue
            k,p=classify(feat(sub))
            sc=(p if (k>0 or REJ_OK) else 0.0)-SPLIT_PEN*cs[c]/cmax
            if best is None or sc>best[0]: best=(sc,c,sub,off)
        if best is None or best[0]<0.3: break
        out.append((ox+start+best[3],best[2])); start=best[1]
        while start<w and cs[start]==0: start+=1
    rem,off=trim(mk[:,start:])
    if rem is not None: out.append((ox+start+off,rem))
    return out
def read(gray,win=None,C=12,dbg=False,collect=None,close=False):
    H,W=gray.shape
    win=win or (max(25,W//10)|1)
    m=binarize(gray,win,C)
    if close: m=dilate3(m)
    n,l,st,_=cv2.connectedComponentsWithStats(m,8)
    comps=[]
    for i in range(1,n):
        x,y,w_,h,a=st[i]
        if a<6 or h<3 or h>H*0.95 or w_>H: continue
        if x<=0 or y<=0 or x+w_>=W or y+h>=H: continue
        comps.append((x,y,w_,h,i))
    digs=[]
    for x,y,w_,h,i in comps:
        if h<0.22*H and False: pass
        if h<8: continue
        mk=(l[y:y+h,x:x+w_]==i).astype(np.uint8)
        for ox,sub in split(mk):
            sh,sw=sub.shape
            k,p=classify(feat(sub))
            if k>0 and p>=0.55 and sh>=0.5*sw: digs.append((x+ox,y,sw,h,k,p,sub))
    if dbg: print(len(comps),'comps',len(digs),'digits')
    if not digs: return []
    # rows: left-to-right chaining (handles tilted lines)
    digs.sort(key=lambda d:(d[0],d[1]))
    rows=[]
    for d in digs:
        cy=d[1]+d[3]/2; best=None
        for r in rows:
            l=r['items'][-1]; lcy=l[1]+l[3]/2; hh=max(l[3],d[3])
            if abs(lcy-cy)<0.5*hh and d[0]-(l[0]+l[2])<3*hh:
                if best is None or abs(lcy-cy)<best[0]: best=(abs(lcy-cy),r)
        if best: best[1]['items'].append(d)
        else: rows.append({'items':[d]})
    for r in rows:
        r['h']=float(np.median([i[3] for i in r['items']]))
        r['cy']=float(np.mean([i[1]+i[3]/2 for i in r['items']]))
    out=[]
    for r in rows:
        rh=r['h']; items=[(d[0],d[2],str(d[4]),d[1]+d[3]/2,d[6]) for d in r['items'] if 0.6*rh<=d[3]<=1.5*rh]
        for _pass in range(2):
          for x,y,w_,h,i in comps:
            cy=y+h/2
            near=min(items,key=lambda d:max(d[0]-(x+w_),x-(d[0]+d[1]),0)) if items else None
            if near is None: break
            ncy=near[3]; gap=max(near[0]-(x+w_),x-(near[0]+near[1]),0)
            fill=st[i][4]/(w_*h)
            if 0.08*rh<=h<=0.6*rh and 0.08*rh<=w_<=0.7*rh and abs(cy-ncy)<0.45*rh and cy>ncy-0.25*rh and gap<=0.8*rh and fill>=0.45 and 0.4<=w_/h<=2.5:
                if not any(abs(it[0]-x)<w_ and abs(it[3]-cy)<h for it in items):
                    items.append((x,w_,'0',cy,None))
        items.sort()
        s='';prev=None
        if collect is not None: collect.append([(c,mk) for x,w_,c,cy,mk in items])
        for x,w_,c,cy,mk in items:
            if prev is not None and x-prev>0.9*rh: s+=' '
            s+=c; prev=x+w_
        if len(s.replace(' ',''))>=2: out.append(s)
    return out
if __name__=='__main__':
    D="/mnt/user-data/attachments/0478c350-ebeb-5953-b368-f72b3a2d0fc7/"
    im=cv2.imread(D+"9941515d-image.png"); g=cv2.cvtColor(im,cv2.COLOR_BGR2GRAY)
    band=g[int(2340*0.29):int(2340*0.71)]  # approx guide band
    for nm,crop in [('tight',g[1130:1260,150:860]),('band',band)]:
        print(nm,read(crop,dbg=True))
