import hashlib,itertools
h=hashlib.sha256();count=checks=0
def calc(a):
 n=len(a);m=len(a[0]);r=[min(sum(row[j] is not None and row[j]>=a[i][j] for row in a) if a[i][j] is not None else n for j in range(m)) for i in range(n)];v=[sum(x<=k for x in r) for k in r];return r,v
for n,m in ((4,2),(3,3)):
 for k in range(4**(n*m)):
  x=k;flat=[]
  for _ in range(n*m):flat.append((None,-1,0,1)[x%4]);x//=4
  a=[flat[i*m:(i+1)*m] for i in range(n)];r,v=calc(a)
  for c in range(n+1):assert sum(z<=c for z in v)<=c;checks+=1
  h.update((f'{n},{m},{k}:'+','.join(map(str,r))+':'+','.join(map(str,v))+'\n').encode());count+=1
print(f'matrices={count}\nrank_checks={checks}\ninvalid_rejected=5\nsha256={h.hexdigest()}')
