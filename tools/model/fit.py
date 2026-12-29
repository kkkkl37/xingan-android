"""Train one 19-way linear probe.  Validation IDs do not enter the optimizer."""
from features import data,root
import numpy as np
from collections import Counter
import sys
groups=sorted(set(x['group'] for x in data))
def records():
    for t in data:
        path=root/'vectors'/(t['id']+'.npy')
        if path.is_file():
            yield t,(np.load(path).astype('f')+128)*(6/255)
def softmax(z):
    p=np.exp(z-z.max(axis=1,keepdims=True))
    return p/p.sum(axis=1,keepdims=True)
def fit(x,y):
    rng=np.random.default_rng(50)
    w=np.zeros((x.shape[1],len(groups)),dtype='f')
    m=np.zeros_like(w);v=np.zeros_like(w)
    target=np.eye(len(groups),dtype='f')[y]
    steps=0
    for epoch in range(15):
        order=rng.permutation(len(x))
        for lo in range(0,len(x),128):
            steps+=1
            ids=order[lo:lo+128];xb=x[ids]
            diff=softmax(xb@w)-target[ids]
            grad=(xb.T@diff)/len(xb)+.0018*w
            m=.9*m+.1*grad;v=.999*v+.001*grad**2
            rate=.01*(1-epoch/17)
            w-=rate*(m/(1-.9**steps))/(np.sqrt(v/(1-.999**steps))+1e-7)
    return w
def main():
    records_all=list(records())
    assert len({t['id'] for t,_ in records_all})==len(records_all)
    train=[(t,x) for t,x in records_all if t['split']=='train']
    test=[(t,x) for t,x in records_all if t['split']=='validation']
    x=np.concatenate([x for t,x in train])
    y=np.array([groups.index(t['group']) for t,a in train for _ in a])
    xt=np.stack([x[0] for t,x in test]);yt=np.array([groups.index(t['group']) for t,x in test])
    print('train',len(train),'views',len(x),'test',len(test),'source labels',len(set(t['label'] for t,x in records_all)))
    print(Counter(t['group'] for t,x in train))
    w=fit(np.pad(x,((0,0),(0,1)),constant_values=1),y)
    probs=softmax(xt@w[:-1]+w[-1]);pred=probs.argmax(1)
    print('hits',sum(pred==yt),'top-1',np.mean(pred==yt))
    print('group,correct,n,precision(count true/count predicted) >0.6')
    for i,name in enumerate(groups):
        pos=pred==i;ref=yt==i;hit=pos&ref;c=pos&(probs[:,i]>.6)
        print(name,hit.sum(),ref.sum(),(hit&c).sum(),c.sum(),Counter(groups[j] for j in pred[ref&~hit]).most_common(2))
    np.savez(root/'head.npz',w=w,groups=groups,ids=[t['id'] for t,_ in test],probs=probs,y=yt)
if __name__=='__main__':main()
