import sys,cv2,numpy as np
import pipe
w=np.load(sys.argv[1]); pipe.W1,pipe.b1,pipe.W2,pipe.b2=w['W1'],w['b1'],w['W2'],w['b2']
D="/mnt/user-data/attachments/0478c350-ebeb-5953-b368-f72b3a2d0fc7/"
a=cv2.cvtColor(cv2.imread(D+"4adc3855-image.jpg"),cv2.COLOR_BGR2GRAY)
b=cv2.cvtColor(cv2.imread(D+"9941515d-image.png"),cv2.COLOR_BGR2GRAY)
H=a.shape[0]
cases=[(a[1540:1690,780:1230],'a-tight','9647775535137'),(a[int(H*.5):int(H*.92)],'a-band','9647775535137'),(b[1130:1260,150:860],'b-tight','07702491497'),(b[int(2340*.29):int(2340*.71)],'b-band','07702491497')]
for img,t,want in cases:
    W=img.shape[1];ok=0;tot=0
    for div in (14,10,7,5,4):
        for C in (8,12,16):
            r=pipe.read(img,win=(W//div)|1,C=C); tot+=1
            ok+= any(want in x.replace(' ','') for x in r)
    print(t,ok,'/',tot)
