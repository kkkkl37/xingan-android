import csv,random,json,io,urllib.request,time,concurrent.futures
from pathlib import Path
from collections import defaultdict, Counter
from PIL import Image
root=Path(__file__).resolve().parent
names=dict(csv.reader(open(root/'classes50.csv')))
# Limits per source class. Split by source ID, never by crop.
groups={
 'stairs':{'Stairs':220},'seat':{'Stool':74,'Chair':72,'Bench':35},'cat':{'Cat':92},
 'dog':{'Dog':65},'handset':{'Mobile phone':100,'Tablet computer':40},
 'screen':{'Computer monitor':64,'Laptop':64,'Television':48,'Computer keyboard':42},
 'shelves':{'Bookcase':64,'Shelf':58,'Wine rack':16},'blind':{'Window blind':64,'Window':38},
 'waste':{'Waste container':110},'cart':{'Cart':106},'wheelchair':{'Wheelchair':94},'ladder':{'Ladder':76},
 'box':{'Box':98},'tree':{'Tree':92},'door':{'Door':105},
 'plant':{'Flowerpot':70,'Vase':46},'bag':{'Backpack':55,'Suitcase':46,'Handbag':32},
 'table':{'Desk':42,'Kitchen & dining room table':44,'Coffee table':42},
 'other':{k:23 for k in ['Book','Umbrella','Ball','Bicycle','Bus','Car','Building','Person','Couch','Street light','Traffic sign','Boat','Bottle','Desk lamp','Wardrobe','Truck','Van','Skateboard','Sink','Wall clock','Train','Office building','Bed','Sculpture','Bicycle wheel','Fountain']}}
targets={k:(group,lim) for group,g in groups.items() for k,lim in g.items()}
def select():
 allrows=[];used=set();rng=random.Random(57)
 for split,path in [('validation','val.csv'),('train','t0.csv')]:
  choices=defaultdict(list)
  with open(root/path) as f:
   for t in csv.reader(f):
    if len(t)<13 or t[10:12]!=['0','0']:continue
    label=names.get(t[2])
    if label not in targets:continue
    l,r,u,b=map(float,t[4:8]); size=(r-l)*(b-u)
    if size<.032 or min(b-u,r-l)<.09:continue
    key=rng.random()+.16*int(t[8])+.07*int(t[9])+.35*(size<.11)
    choices[label].append((key,t[0],[l,u,r,b]))
  for label,(group,lim) in targets.items():
   left=lim if split=='train' else max(5,round(lim*.21))
   for _,iid,bb in sorted(choices[label]):
    if iid in used:continue
    used.add(iid);allrows.append(dict(id=iid,box=bb,label=label,group=group,split=split));left-=1
    if not left:break
 rng.shuffle(allrows)
 return allrows
def fetch(t):
 p=root/'samples'/(t['id']+'.jpg')
 if p.is_file():return 1
 uri='https://open-images-dataset.s3.amazonaws.com/'+t['split']+'/'+t['id']+'.jpg'
 for attempt in range(2):
  try:
   with urllib.request.urlopen(uri,timeout=12) as r:data=r.read(7000000)
   with Image.open(io.BytesIO(data)) as im:
    im.thumbnail((800,800));im.convert('RGB').save(p,quality=91)
   return 1
  except Exception as e:
   if attempt: return 0
   time.sleep(.4)
if __name__=='__main__':
 (root/'samples').mkdir(exist_ok=True)
 a=select(); (root/'manifest.json').write_text(json.dumps(a,indent=1))
 print(len(a),Counter(t['group'] for t in a),flush=True)
 n=0
 with concurrent.futures.ThreadPoolExecutor(14) as ex:
  for i,v in enumerate(ex.map(fetch,a)):
   n+=v
   if i%150==0:print(i+1,n,flush=True)
 print('success',n,flush=True)
