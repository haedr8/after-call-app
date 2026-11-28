import numpy as np, cv2, random
from PIL import Image, ImageDraw, ImageFont
from core import feat
random.seed(1); np.random.seed(1)
fonts=['/usr/share/fonts/truetype/freefont/FreeSerifBold.ttf','/usr/share/fonts/truetype/freefont/FreeMono.ttf','/usr/share/fonts/truetype/freefont/FreeSerif.ttf','/usr/share/fonts/truetype/freefont/FreeMonoBold.ttf','/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-Bold.ttf','/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf','/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf','/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf']
AR='٠١٢٣٤٥٦٧٨٩'; FA='۰۱۲۳۴۵۶۷۸۹'
letters=[chr(c) for c in range(0x0621,0x064B) if chr(c) not in 'ءئؤ']+list('ہھںے۔،؟')
def render(ch,font,size=96):
    im=Image.new('L',(size*2,size*2),0); d=ImageDraw.Draw(im)
    d.text((size//2,size//4),ch,font=ImageFont.truetype(font,size),fill=255)
    a=np.array(im); ys,xs=np.where(a>60)
    if len(ys)==0: return None
    return a[ys.min():ys.max()+1,xs.min():xs.max()+1]
def aug(g):
    h,w=g.shape; pad=30
    c=np.zeros((h+2*pad,w+2*pad),np.uint8); c[pad:pad+h,pad:pad+w]=g
    H,W=c.shape
    ang=np.random.uniform(-14,14); sh=np.random.uniform(-0.25,0.25)
    sx=np.random.uniform(0.75,1.25); sy=np.random.uniform(0.75,1.25)
    M=np.array([[sx,sh,0],[0,sy,0]],np.float32)
    R=cv2.getRotationMatrix2D((W/2,H/2),ang,1.0)
    M2=(np.vstack([R,[0,0,1]])@np.vstack([M,[0,0,1]]))[:2]
    M2[:,2]+= (np.array([W,H])/2 - M2[:,:2]@np.array([W/2,H/2]))
    big=cv2.warpAffine(c,M2,(W*2,H*2),flags=cv2.INTER_LINEAR)
    # perspective-ish
    src=np.float32([[0,0],[W*2,0],[W*2,H*2],[0,H*2]])
    j=np.random.uniform(-0.08,0.08,(4,2))*np.array([W*2,H*2])
    P=cv2.getPerspectiveTransform(src,(src+j).astype(np.float32))
    big=cv2.warpPerspective(big,P,(W*2,H*2))
    # thickness
    k=random.choice([0,0,1,2,-1])
    if k>0: big=cv2.dilate(big,np.ones((k*2+1,)*2,np.uint8))
    if k<0: big=cv2.erode(big,np.ones((3,3),np.uint8))
    # scale to a random small size (resolution variety) then blur
    tgt=np.random.uniform(24,90); s=tgt/max(big.shape)*2.2
    sm=cv2.resize(big,None,fx=s,fy=s,interpolation=cv2.INTER_AREA)
    sm=cv2.GaussianBlur(sm,(0,0),np.random.uniform(0.3,2.2))
    sm=sm.astype(np.float32)*np.random.uniform(0.5,1.0)+np.random.uniform(0,60)
    sm+=np.random.normal(0,np.random.uniform(0,12),sm.shape)
    sm=np.clip(sm,0,255).astype(np.uint8)
    thr=np.random.uniform(0.3,0.6)*sm.max()
    m=(sm>thr).astype(np.uint8)
    n,l,st,_=cv2.connectedComponentsWithStats(m,8)
    if n<2: return None
    i=1+np.argmax(st[1:,4]); x,y,w,h,a=st[i]
    if a<20 or w<4 or h<4: return None
    return (l[y:y+h,x:x+w]==i).astype(np.uint8)

import multiprocessing as mp, sys
def job(args):
    kind,seed,n=args
    random.seed(seed); np.random.seed(seed)
    X=[];Y=[]
    if kind=='d':
        for _ in range(n):
            d=random.randint(1,9); ch=AR[d] if random.random()<0.78 else FA[d]
            g=render(ch,random.choice(fonts)); 
            if g is None: continue
            m=aug(g)
            if m is not None: X.append(feat(m)); Y.append(d)
    elif kind=='l':
        for _ in range(n):
            g=render(random.choice(letters),random.choice(fonts))
            if g is None: continue
            m=aug(g)
            if m is not None: X.append(feat(m)); Y.append(0)
    else:
        for _ in range(n):
            h=np.random.randint(8,60); w=np.random.randint(8,80)
            t=random.choice(['hbar','blob','box'])
            if t=='hbar': m=np.ones((max(2,h//8),w),np.uint8)
            elif t=='blob': m=np.ones((h,w),np.uint8)
            else:
                m=np.ones((h,w),np.uint8); m[2:-2,2:-2]=0
            X.append(feat(m)); Y.append(0)
    return np.array(X,np.float32),np.array(Y)
if __name__=='__main__':
    jobs=[('d',i,2500) for i in range(8)]+[('l',100+i,1500) for i in range(8)]+[('b',200,1500)]
    with mp.Pool(mp.cpu_count()) as p: r=p.map(job,jobs)
    X=np.concatenate([a for a,b in r]);Y=np.concatenate([b for a,b in r])
    np.savez('data.npz',X=X,Y=Y); print(X.shape,np.bincount(Y))
