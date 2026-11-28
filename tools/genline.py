import numpy as np, cv2, random, sys
from PIL import Image, ImageDraw, ImageFont
import gen, pipe
_w=np.load('w2.npz'); pipe.W1,pipe.b1,pipe.W2,pipe.b2=_w['W1'],_w['b1'],_w['W2'],_w['b2']
from core import feat
AR='٠١٢٣٤٥٦٧٨٩';FA='۰۱۲۳۴۵۶۷۸۹'
def sample():
    n=random.randint(8,13); s=[]
    for i in range(n):
        if i>2 and random.random()<0.15: s.append(' ')
        s.append(str(random.randint(0,9)))
    if random.random()<0.2: s.insert(0,'+')
    size=random.randint(50,130); font=random.choice(gen.fonts); ft=ImageFont.truetype(font,size)
    W=int(size*len(s)*0.85)+100; H=int(size*1.9)
    bgv=random.randint(170,250); fg=random.randint(0,max(0,bgv-90))
    im=Image.new('L',(W,H),bgv); lab=Image.new('L',(W,H),0)
    d=ImageDraw.Draw(im); dl=ImageDraw.Draw(lab); dl.fontmode='1'
    x=40; y=int(size*0.35); labels={}
    fa=random.random()<0.2
    for i,c in enumerate(s):
        if c==' ': x+=int(size*random.uniform(0.2,0.5)); continue
        ch=c if c=='+' else (FA if fa else AR)[int(c)]
        d.text((x,y),ch,font=ft,fill=fg); dl.text((x,y),ch,font=ft,fill=i+1)
        labels[i+1]=-1 if c=='+' else int(c)
        x+=int(ft.getlength(ch)*random.uniform(0.85,1.15))
    a=np.array(im).astype(np.float32); L=np.array(lab)
    # text around (rejects): random arabic letters line above/below sometimes
    if random.random()<0.4:
        t=''.join(random.choice(gen.letters) for _ in range(random.randint(3,9)))
        ii=Image.fromarray(a.astype(np.uint8)); ImageDraw.Draw(ii).text((40,int(size*1.2)),t,font=ImageFont.truetype(font,int(size*0.7)),fill=fg)
        a=np.array(ii).astype(np.float32)
    ang=np.random.uniform(-7,7); sh=np.random.uniform(-0.2,0.2)
    M=cv2.getRotationMatrix2D((W/2,H/2),ang,1.0); M[0,1]+=sh
    a=cv2.warpAffine(a,M,(W,H),borderValue=bgv); L=cv2.warpAffine(L,M,(W,H),flags=cv2.INTER_NEAREST)
    j=np.random.uniform(-0.05,0.05,(4,2))*np.array([W,H]); src=np.float32([[0,0],[W,0],[W,H],[0,H]])
    P=cv2.getPerspectiveTransform(src,(src+j).astype(np.float32))
    a=cv2.warpPerspective(a,P,(W,H),borderValue=bgv); L=cv2.warpPerspective(L,P,(W,H),flags=cv2.INTER_NEAREST)
    sc=np.random.uniform(0.35,1.0)
    a=cv2.resize(a,None,fx=sc,fy=sc,interpolation=cv2.INTER_AREA); L=cv2.resize(L,(a.shape[1],a.shape[0]),interpolation=cv2.INTER_NEAREST)
    a=cv2.GaussianBlur(a,(0,0),np.random.uniform(0.3,2.0))
    gy=np.linspace(0,np.random.uniform(-50,50),a.shape[0])[:,None]
    a=a+gy+np.random.normal(0,np.random.uniform(0,10),a.shape)
    if random.random()<0.3:  # moire / screen texture
        yy,xx=np.mgrid[0:a.shape[0],0:a.shape[1]]; a+=np.random.uniform(3,12)*np.sin(xx*np.random.uniform(0.5,2)+yy*np.random.uniform(0.5,2))
    return np.clip(a,0,255).astype(np.uint8),L,labels
def comps_of(g,L,labels):
    Hh,Ww=g.shape; X=[];Y=[]
    div=random.choice([10,7,5]); m=pipe.binarize(g,(Ww//div)|1,12)
    n,l,st,_=cv2.connectedComponentsWithStats(m,8)
    for i in range(1,n):
        x,y,w,h,ar=st[i]
        if ar<12 or h<8 or h>Hh*0.95 or w>Hh: continue
        mk=(l[y:y+h,x:x+w]==i).astype(np.uint8)
        for ox,sub in pipe.split(mk):
            sh_,sw=sub.shape
            lab=L[y:y+h,x+ox:x+ox+sw][sub>0]
            lab=lab[lab>0]
            if len(lab)<0.3*sub.sum():
                if random.random()<0.5: X.append(feat(sub));Y.append(0)
                continue
            v,c=np.unique(lab,return_counts=True); k=v[c.argmax()]
            if c.max()<0.8*len(lab): continue
            t=labels.get(int(k))
            if t is None: continue
            if t==-1: X.append(feat(sub));Y.append(0); continue
            if t==0: continue
            X.append(feat(sub));Y.append(t)
    return X,Y
def job(seed):
    random.seed(seed);np.random.seed(seed);X=[];Y=[]
    for _ in range(int(sys.argv[2])):
        g,L,lb=sample(); x,y=comps_of(g,L,lb); X+=x;Y+=y
    return np.array(X,np.float32),np.array(Y)
if __name__=='__main__':
    import multiprocessing as mp
    with mp.Pool(2) as p: r=p.map(job,[1000+i for i in range(int(sys.argv[1]))])
    X=np.concatenate([a for a,b in r]);Y=np.concatenate([b for a,b in r])
    np.savez('line.npz',X=X,Y=Y);print(X.shape,np.bincount(Y))
