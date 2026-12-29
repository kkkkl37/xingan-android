from collect import *
pool=defaultdict(list)
exclude={t['id'] for t in json.loads((root/'manifest.json').read_text())}
with open(root/'test.csv') as src:
 for t in csv.reader(src):
    if len(t)<13 or t[10:12]!=['0','0'] or t[0] in exclude: continue
    label=names.get(t[2])
    if label not in targets: continue
    x,r,y,b=map(float,t[4:8])
    if (r-x)*(b-y)<.032 or min(r-x,b-y)<.09:continue
    group=targets[label][0]
    item=dict(id=t[0],box=[x,y,r,b],label=label,group=group,split='test')
    pool[group].append(item)
rng=random.Random(501)
test=[]
for group in sorted(pool,key=lambda k:len(pool[k])):
 rng.shuffle(pool[group])
 n=0
 for t in pool[group]:
    if t['id'] in exclude:continue
    exclude.add(t['id']);test.append(t);n+=1
    if n==(50 if group=='stairs' else 20):break
(root/'holdout.json').write_text(json.dumps(test))
with concurrent.futures.ThreadPoolExecutor(10) as ex:
 print('downloaded',sum(ex.map(fetch,test)),len(test))
