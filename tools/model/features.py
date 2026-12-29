"""Frozen EfficientNet-Lite0 features on Open Images. Raw images stay outside the app."""
from pathlib import Path
import json,time,sys
import numpy as np
from PIL import Image
from ai_edge_litert.interpreter import Interpreter
root=Path(__file__).resolve().parent
data=json.loads((root/'manifest.json').read_text())
def crop(im,t,grow):
    w,h=im.size
    x,y,r,b=t['box']
    dx=(r-x)*grow; dy=(b-y)*grow
    return im.crop((max(0,int((x-dx)*w)),max(0,int((y-dy)*h)),min(w,int((r+dx)*w)),min(h,int((b+dy)*h))))
def main():
    model=Interpreter(model_path=sys.argv[1],experimental_preserve_all_tensors=True,num_threads=2)
    model.allocate_tensors()
    (root/'vectors').mkdir(exist_ok=True)
    def feature(im):
        arr=np.asarray(im.resize((224,224),Image.Resampling.BILINEAR))
        model.set_tensor(164,arr[None])
        model.invoke()
        return model.get_tensor(161)[0]
    while True:
        n=0
        for t in data:
            p=root/'samples'/(t['id']+'.jpg')
            out=root/'vectors'/(t['id']+'.npy')
            if out.exists() or not p.is_file(): continue
            try:
                im=Image.open(p).convert('RGB')
                views=[crop(im,t,.12)]
                if t['split']=='train':
                    views+=[crop(im,t,.34).transpose(Image.Transpose.FLIP_LEFT_RIGHT),crop(im,t,.025)]
                np.save(out,np.stack([feature(v) for v in views]))
                n+=1
            except OSError:
                continue
        print('new',n,'total',len(list((root/'vectors').glob('*.npy'))),flush=True)
        if len(sys.argv)<3 or (root/'done').exists() or len(list((root/'vectors').glob('*.npy')))==len(data): break
        time.sleep(6)
if __name__=='__main__': main()
