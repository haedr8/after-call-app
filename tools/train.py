import numpy as np
from sklearn.neural_network import MLPClassifier
from sklearn.model_selection import train_test_split
d=np.load('data.npz');X,Y=d['X'],d['Y']
Xt,Xv,Yt,Yv=train_test_split(X,Y,test_size=0.15,random_state=0,stratify=Y)
m=MLPClassifier((96,),activation='relu',max_iter=60,alpha=1e-4,random_state=0,early_stopping=True)
m.fit(Xt,Yt); print('val acc',m.score(Xv,Yv))
W1,W2=m.coefs_;b1,b2=m.intercepts_
np.savez('w.npz',W1=W1,b1=b1,W2=W2,b2=b2)
import struct
with open('digits.bin','wb') as f:
    f.write(struct.pack('>iii',W1.shape[0],W1.shape[1],W2.shape[1]))
    for a in (W1,b1,W2,b2): f.write(a.astype('>f4').tobytes())
print(W1.shape,W2.shape)
