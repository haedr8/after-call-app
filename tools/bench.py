import numpy as np, cv2, random, sys, re
from PIL import Image, ImageDraw, ImageFont
import pipe, gen
CLOSE=[False]
w=np.load(sys.argv[1] if len(sys.argv)>1 else 'w_ab.npz'); pipe.W1,pipe.b1,pipe.W2,pipe.b2=w['W1'],w['b1'],w['W2'],w['b2']
AR='٠١٢٣٤٥٦٧٨٩';FA='۰۱۲۳۴۵۶۷۸۹'
iq=re.compile(r'7[3-9]\d{8}')
def iraqi(d):
    if len(d)==11 and d[0]=='0' and iq.fullmatch(d[1:]): return d
    if len(d)==10 and iq.fullmatch(d): return '0'+d
    if d.startswith('0964'): d=d[1:]
    if d.startswith('964'):
        r=d[3:]; r=r[1:] if r.startswith('0') else r
        if iq.fullmatch(r): return '0'+r
    if 11<=len(d)<=15 and iq.fullmatch(d[-10:]) and ('00964'.endswith(d[:-10]) or '009640'.endswith(d[:-10])): return '0'+d[-10:]
def extract(lines):
    out=set()
    for ln in lines:
        for m in re.finditer(r'\d[\d ]{6,20}\d',ln):
            d=m.group().replace(' ','')
            d=d[2:] if d.startswith('00') else d
            r=iraqi(d) if 8<=len(d)<=15 else None
            if r: out.add(r)
            g=m.group().split()
            if len(g)>1:
                r=iraqi(''.join(g[::-1]))
                if r: out.add(r)
    return out
def mknum():
    pre=random.choice(['07','7','07','+9647','009647','9647'])
    pre={'07':'07','7':'7','+9647':'+9647','009647':'009647','9647':'9647'}[pre]
    d=random.choice('3789')+''.join(random.choice('0123456789') for _ in range(8))
    d=random.choice('7')+d  # 77x,78x,79x,75x,...
    body=pre[:-1]+d if pre[-1]=='7' else pre+d
    if pre.endswith('7'): body=pre+d[1:]
    return body
def make(num,font,size):
    sp=random.random()<0.5
    s=num
    if sp:
        k=random.choice([3,4]); 
        s=num[:-7]+' '+num[-7:-4]+' '+num[-4:] if random.random()<0.5 else ' '.join([num[i:i+k] for i in range(0,len(num),k)])
    ar=True
    t=''.join((AR[int(c)] if random.random()<0.9 else FA[int(c)]) if c.isdigit() and ar else c for c in s)
    ft=ImageFont.truetype(font,size)
    im=Image.new('L',(int(size*len(t)*0.9)+80,int(size*1.9)),235); d=ImageDraw.Draw(im)
    x=40
    for ch in t:
        if ch==' ': x+=int(size*0.35); continue
        d.text((x,size*0.35),ch,font=ft,fill=60)
        x+=int(ft.getlength(ch))
    a=np.array(im).astype(np.float32)
    H,W=a.shape
    sh=np.random.uniform(-0.15,0.15); ang=np.random.uniform(-6,6)
    M=cv2.getRotationMatrix2D((W/2,H/2),ang,1.0); M[0,1]+=sh
    a=cv2.warpAffine(a,M,(W,H),borderValue=235)
    j=np.random.uniform(-0.04,0.04,(4,2))*np.array([W,H]); src=np.float32([[0,0],[W,0],[W,H],[0,H]])
    a=cv2.warpPerspective(a,cv2.getPerspectiveTransform(src,(src+j).astype(np.float32)),(W,H),borderValue=235)
    sc=np.random.uniform(0.7,1.0); a=cv2.resize(a,None,fx=sc,fy=sc,interpolation=cv2.INTER_AREA)
    a=cv2.GaussianBlur(a,(0,0),np.random.uniform(0.3,1.8))
    # lighting gradient + noise
    gy=np.linspace(0,np.random.uniform(-40,40),a.shape[0])[:,None]; a=a+gy+np.random.normal(0,np.random.uniform(0,8),a.shape)
    return np.clip(a,0,255).astype(np.uint8),num
def run(n=300,seed=3):
    random.seed(seed);np.random.seed(seed)
    ok=0;bad=[]
    for _ in range(n):
        num=mknum()
        # truth normalized
        d=re.sub(r'\D','',num); d=d[2:] if d.startswith('00') else d; truth=iraqi(d)
        img,_=make(num,random.choice(gen.fonts),random.randint(60,120))
        W=img.shape[1]; found=set()
        for div in (10,7,5):
            for cl in CLOSE: found|=extract(pipe.read(img,win=(W//div)|1,C=12,close=cl))
        if truth in found: ok+=1
        else: bad.append((num,found))
    print('exact',ok,'/',n); return bad
if __name__=='__main__':
    bad=run()
    for b in bad[:12]: print(b)
