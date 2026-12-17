from pathlib import Path
import csv,re
out=Path(__file__).resolve().parent
root=out.parents[1]
registry=next(out.parent.glob('*v15*')).read_text()
items={}
for n,desc in re.findall(r'^(\d{3}) (.+)',registry,re.M):items.setdefault(int(n),desc)
assert set(items)==set(range(1,611))
def hits(folder,n):return folder.get(n,[])
def lookup(files):
 d={}
 for p,t in files:
  for i in set(map(int,re.findall(r'(?i)\bSYN[-_ ]?(\d+)\b',t))):d.setdefault(i,[]).append(p.name)
 return d
def read(d):return [(p,p.read_text()) for p in (root/'app/src'/d).rglob('*.kt')]
main,test=lookup(read('main')),lookup(read('test'))
counts=[0]*4
with (out/'registru.csv').open('w',encoding='utf-8-sig') as f:
 w=csv.writer(f);w.writerow(['ID','Referință istorică','Mențiuni sursă','Mențiuni teste','Statut'])
 for i in sorted(items):
  a,b=hits(main,i),hits(test,i)
  counts[bool(a)+2*bool(b)]+=1
  w.writerow([f'SYN-{i:03}',items[i],', '.join(a),', '.join(b),'Reverificare necesară'])
print(counts)
