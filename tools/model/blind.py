from pathlib import Path
from features import root,crop,data
import numpy as np,zipfile
from PIL import Image
from ai_edge_litert.interpreter import Interpreter
from collections import Counter
model=root.parents[1]/'app/src/main/assets/efficientnet_lite0.tflite'
net=Interpreter(model_content=model.read_bytes(),num_threads=2);net.allocate_tensors()
names=zipfile.ZipFile(model).read("labels_without_background.txt").decode().splitlines()
def classify(im):
    arr=np.asarray(im.resize((224,224),Image.Resampling.BILINEAR))
    net.set_tensor(164,arr[None]);net.invoke()
    p=net.get_tensor(net.get_output_details()[0]['index'])[0]
    idx=np.argsort(-p)[:24]
    return '\t'.join('%s=%.5f'%(names[i],p[i]) for i in idx)
def encode(im,group,id):
    img=im.resize((256,448),Image.Resampling.BILINEAR)
    y=np.array(img,dtype=np.int32)@np.array([3,6,1])
    x=y.reshape(112,4,64,4).sum((1,3))//160
    region=crop(im,{'box':[.15,.23,.85,.94]},0)
    print(group,id,x.astype(np.uint8).tobytes().hex(),classify(region),classify(im),file=out,sep='|')
import json
data=json.loads((root/'holdout.json').read_text())
with open(root/'blind.txt','w') as out:
    for t in data:
        if t['split']!='test':continue
        p=root/'samples'/(t['id']+'.jpg')
        encode(crop(Image.open(p).convert('RGB'),t,.12),t['group'],t['id'])


rows=[line.rstrip().split('|') for line in (root/'blind.txt').read_text().splitlines()]
pred=[next(t for t in row[4].split(chr(9)) if t.startswith('walk/')).split('=')[0][5:] for row in rows]
print('Independent crop top-1',sum(row[0]==y for row,y in zip(rows,pred)),len(rows))
