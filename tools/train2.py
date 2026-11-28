import numpy as np, pickle, sys, random, cv2
from sklearn.neural_network import MLPClassifier
import gen
from core import feat
use=sys.argv[1].split(',')   # which real sets to include
out=sys.argv[2]
d=np.load('data.npz');e=np.load('line.npz');X=[d['X'],e['X']];Y=[d['Y'],e['Y']]
real=pickle.load(open('real.pkl','rb'))
random.seed(5);np.random.seed(5)
RX=[];RY=[]
for k in use:
    for lab,mk in real[k]:
        g=(mk*255).astype(np.uint8)
        # pad tiny masks up for aug stability
        g=cv2.resize(g,None,fx=3,fy=3,interpolation=cv2.INTER_LINEAR)
        for _ in range(70):
            m=gen.aug(g)
            if m is not None: RX.append(feat(m));RY.append(lab)
        RX.append(feat(mk));RY.append(lab)
if RX: X.append(np.array(RX,np.float32));Y.append(np.array(RY)); print('real aug',len(RX))
X=np.concatenate(X);Y=np.concatenate(Y)
m=MLPClassifier((128,),activation='relu',max_iter=80,alpha=1e-4,random_state=0,early_stopping=True)
m.fit(X,Y); print('acc',m.score(X,Y))
W1,W2=m.coefs_;b1,b2=m.intercepts_
np.savez(out,W1=W1,b1=b1,W2=W2,b2=b2)
