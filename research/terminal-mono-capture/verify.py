import hashlib,struct,math,csv,json,pathlib
root=pathlib.Path(__file__).parent
p=root/'../terminal-direct-gate-capture/ACTUAL_DIRECT.bin';b=p.read_bytes();assert hashlib.sha256(b).hexdigest()=='dc09e9c60294a83a76b09904836522d887d60551f8efb3a1d9528912ac05eab8'
rows=[]
def fixture(n,dips,noise=True):return [(i/720.,-.03 if i in dips else (i%7-3)*.0001 if noise else 0.,.0001) for i in range(n)]
rows.extend([fixture(39,set()),fixture(240,set(),False),fixture(240,set()),fixture(240,set(range(100,106))),fixture(240,set(range(100,106))|set(range(160,166))),fixture(240,set(range(5))),fixture(240,{100,101})])
assert b[:4]==b'DGC1';pos=4;n,=struct.unpack_from('>i',b,pos);pos+=4;assert n==4
for i in range(n):
 _,_,k=struct.unpack_from('>qii',b,pos);pos+=16;x=[]
 for j in range(k):
  t,f,e,raw,err=struct.unpack_from('>5d',b,pos);pos+=40;x.append((t,f,e))
 rows.append(x)
I=lambda v:struct.pack('>q',v)
D=lambda v:struct.pack('>d',v)
bits=lambda d:str(struct.unpack('>q',D(d))[0])
null=lambda x:'null' if x is None else str(x)
def assess(inp):
 r={};
 for t,f,e in inp:
  if math.isfinite(t) and math.isfinite(f) and t not in r:r[t]=(t,f,e)
 a=sorted(r.values());n=len(a)
 h=hashlib.sha256(b'HUNTER_MONO_PREPARED_V1\0'+I(n));
 for t,f,e in a:h.update(D(t)+D(f)+I(1)+D(e))
 digest=h.hexdigest();tested=below=invalid=0;groups=None;peak=None;qual=None;length=None;gd=None
 def result(o):return [str(len(inp)),str(n),o,null(qual),str(tested),str(below),null(None if groups is None else len(groups)),null(length),null(peak),str(invalid),digest,null(gd)]
 if n<40:return result('TOO_FEW_DISTINCT_CADENCES')
 base=sorted(f for t,f,e in a)[n//2];noise=1.4826*sorted(abs(f-base) for t,f,e in a)[n//2]
 if not math.isfinite(noise) or noise<=0:return result('INVALID_SCATTER')
 steps=sorted(a[i][0]-a[i-1][0] for i in range(1,n));cad=steps[len(steps)//2]
 if not math.isfinite(cad) or cad<=0:return result('INVALID_CADENCE')
 sc=[];groups=[]
 for i,(t,f,e) in enumerate(a):
  sigma=max(noise,e if math.isfinite(e) and e>0 else noise);tested+=1;v=(base-f)/sigma
  if math.isfinite(v):sc.append(v)
  else:invalid+=1
  if base-f<3*sigma:continue
  below+=1
  if groups and i==groups[-1][-1]+1 and t-a[groups[-1][-1]][0]<=1.5*cad:groups[-1].append(i)
  else:groups.append([i])
 peak=bits(max(sc)) if sc else None;length=max(map(len,groups),default=0);q=[g for g in groups if len(g)>=3];qual=len(q)
 gh=hashlib.sha256(b'HUNTER_MONO_GROUPS_V1\0'+I(len(groups)))
 for g in groups:
  gh.update(I(len(g)));gh.update(b''.join(I(x) for x in g))
 gd=gh.hexdigest()
 if qual!=1:return result('ZERO_QUALIFYING_GROUPS' if qual==0 else 'MULTIPLE_QUALIFYING_GROUPS')
 i,j=q[0][0],q[0][-1]
 return result('GROUP_UNBRACKETED_OR_OVERLONG' if i==0 or j==n-1 or a[i][0]-a[i-1][0]>1.5*cad or a[j+1][0]-a[j][0]>1.5*cad or abs(a[i-1][1]-base)>2*noise or abs(a[j+1][1]-base)>2*noise or a[j][0]-a[i][0]>1 else 'SCREEN_DIP')
actual=list(csv.reader((root/'LOCAL.tsv').open(),delimiter='\t'));assert len(actual)==len(rows)==11
for i,row in enumerate(rows):assert actual[i]==[str(i)]+assess(row),(i,actual[i],assess(row))
print(json.dumps({'synthetic_cases':7,'prior_public_periodic_series_counterfactual':4,'rows_real':sum(map(len,rows[7:])),'outcomes':[r[3] for r in actual[7:]],'qualified_groups':[int(r[4]) for r in actual[7:]],'Kotlin_original_vs_capture_exact_result':11,'independent_Python_all_fields':11,'input_sha256':hashlib.sha256(b).hexdigest(),'local_result_sha256':hashlib.sha256((root/'LOCAL.tsv').read_bytes()).hexdigest(),'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
