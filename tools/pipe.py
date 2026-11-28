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
def split(mk,ox=0,depth=0):
    h,w=mk.shape
    if w>1.3*h and depth<3 and w>=8:
        cs=mk.sum(0)
        a=int(w*0.35);b=max(a+1,int(w*0.65)+1)
        c=a+int(np.argmin(cs[a:b]))
        L=mk[:,:c];R=mk[:,c:]
        out=[]
        for sub,o in ((L,ox),(R,ox+c)):
            cols=np.where(sub.sum(0)>0)[0]
            if len(cols)==0: continue
            sub=sub[:,cols[0]:cols[-1]+1]; o+=cols[0]
            out+=split(sub,o,depth+1)
        return out
    return [(ox,mk)]
def read(gray,win=None,C=12,dbg=False,collect=None):
    H,W=gray.shape
    win=win or (max(25,W//10)|1)
    m=binarize(gray,win,C)
    n,l,st,_=cv2.connectedComponentsWithStats(m,8)
    comps=[]
    for i in range(1,n):
        x,y,w_,h,a=st[i]
        if a<12 or h<8 or h>H*0.95 or w_>H: continue
        if x<=0 or y<=0 or x+w_>=W or y+h>=H: continue
        comps.append((x,y,w_,h,i))
    digs=[]
    for x,y,w_,h,i in comps:
        if h<0.22*H and False: pass
        mk=(l[y:y+h,x:x+w_]==i).astype(np.uint8)
        for ox,sub in split(mk):
            sh,sw=sub.shape
            k,p=classify(feat(sub))
            if k>0 and p>=0.55 and sh>=0.5*sw: digs.append((x+ox,y,sw,h,k,p,sub))
    if dbg: print(len(comps),'comps',len(digs),'digits')
    if not digs: return []
    # rows
    digs.sort(key=lambda d:d[1]+d[3]/2)
    rows=[]
    for d in digs:
        cy=d[1]+d[3]/2
        for r in rows:
            if abs(r['cy']-cy)<0.5*r['h']: r['items'].append(d); r['cy']=np.mean([i[1]+i[3]/2 for i in r['items']]); r['h']=np.median([i[3] for i in r['items']]); break
        else: rows.append({'cy':cy,'h':d[3],'items':[d]})
    out=[]
    for r in rows:
        rh=r['h']; items=[(d[0],d[2],str(d[4]),d[1]+d[3]/2,d[6]) for d in r['items'] if 0.6*rh<=d[3]<=1.5*rh]
        for x,y,w_,h,i in comps:
            cy=y+h/2
            if 0.12*rh<=h<=0.6*rh and 0.12*rh<=w_<=0.7*rh and abs(cy-r['cy'])<0.5*rh and cy>r['cy']-0.1*rh:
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
