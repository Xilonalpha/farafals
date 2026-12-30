"""Freeze all already-reported public 3152 screen members, assess geometry without protected data."""
import pathlib,json,hashlib,collections,csv,math,sqlite3
from decimal import Decimal
import numpy as np
from scipy.spatial import cKDTree
from scipy.sparse.csgraph import maximum_bipartite_matching
from scipy.sparse import csr_matrix
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=(P/'RESULT_RANGE_070.json').read_bytes();assert H(prior)=='1174a34a06ff33f2b64cd8fcb061fabf8cd128c182e6cb2806089e5d9356e82f'
# Independently reconstitute exactly the already admitted public metadata from the audited source.
src=P/'audit_range_070.py';code=src.read_text();ns={'__file__':str(src.resolve())}
exec(compile(code[:code.index('# Apply only previously established')],str(src),'exec'),ns)
pub=ns['public_tic_by_dr3'];nominal=ns['nominal'];unique=ns['unique'];E=ns['E'];flags=ns['oldflags'];historical=ns['ns']['good'];D=ns['ns']['D'];x=ns['x']
members={pub[i] for i in nominal&unique.keys()}&historical-flags-E;assert len(members)==3152
assert set(pub.values()) >= members
id_by_tic={v:k for k,v in pub.items()};map_by_tic={r['requested_tic']:r for r in x}
T={}
for s,h in [(99,'39cf8d8e933bd949a7cb3aa54df7eb379afc249a458acf5098c8365d355924e9'),(100,'ee7908bc46656d1c0370c1762c5a7a83b04c14a8d1b2fe0cf7bb0690a157d7c0')]:
 b=(P.parent/f'public-precision-frame/raw/targetlist-S{s:03d}.csv').read_bytes();assert H(b)==h;rows=list(csv.DictReader(l for l in b.decode().splitlines()if not l.startswith('#')));T[s]={int(r['TICID']):r for r in rows};assert len(T[s])==13000 and members<=T[s].keys()
def cbv(r):
 c=int(r['Camera']);d=int(r['CCD']);assert c in range(1,5) and d in range(1,5);return (c,0 if c<3 else d)
def stats(a):return {'min':float(np.min(a)),'median':float(np.median(a)),'p95':float(np.quantile(a,.95)),'max':float(np.max(a))}
def unit(a,d):
 a=np.deg2rad(a);d=np.deg2rad(d);return np.c_[np.cos(d)*np.cos(a),np.cos(d)*np.sin(a),np.sin(d)]
def ang(a,b,c,d):
 a,b,c,d=map(math.radians,(a,b,c,d));v=math.sin((d-b)/2)**2+math.cos(b)*math.cos(d)*math.sin((c-a)/2)**2;return math.degrees(2*math.asin(math.sqrt(min(1,max(0,v)))))*3600
ordered=sorted(members);screen=[]
for tic in ordered:
 dr3=id_by_tic[tic];r=map_by_tic[tic];assert len(r['dr2'])==1 and len(r['dr3'])==1
 screen.append({'tic':tic,'dr2':int(r['dr2'][0]),'dr3':dr3,'dr4_local_probable':unique[dr3],'sectors':{str(s):{'camera':int(T[s][tic]['Camera']),'ccd':int(T[s][tic]['CCD']),'ra':T[s][tic]['RA'],'dec':T[s][tic]['Dec'],'cdpp1h_ppm':str(D[s][tic])}for s in(99,100)}})
assert len({r['dr4_local_probable']for r in screen})==len(screen)
# Local public membership file not uploaded; deterministic byte hash only.
raw=(json.dumps(screen,sort_keys=True,separators=(',',':'))+'\n').encode()
(P/'PUBLIC_SCREENING_FRAME_3152.local.json').write_bytes(raw)
out={'scope':'FROZEN_PUBLIC_SCREEN_ONLY_NO_PROTECTED_CHECK_OR_NULL_CERTIFICATION','public_screen_rows':len(screen),'local_membership_sha256':H(raw),'distinct_tic':len({r['tic']for r in screen}),'distinct_dr2':len({r['dr2']for r in screen}),'distinct_dr3':len({r['dr3']for r in screen}),'distinct_local_probable_dr4':len({r['dr4_local_probable']for r in screen}),'geometry':{},'prior_preserved_4737':len(historical),'no_photometry':True,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
allpairs={}
for s in (99,100):
 r=np.array([(float(T[s][tic]['RA']),float(T[s][tic]['Dec']))for tic in ordered]);v=unit(r[:,0],r[:,1]);tree=cKDTree(v);d,ix=tree.query(v,k=2,workers=1)
 assert np.all(d[:,0]<1e-12)
 near=np.degrees(2*np.arcsin(d[:,1]/2))*3600
 for i,j in enumerate(ix[:,1]):
  assert abs(near[i]-ang(*r[i],*r[j]))<1e-7
 count={};pairs={}
 for arc in (21,42,63,105):
  threshold=2*math.sin(math.radians(arc/3600)/2);q=tree.query_pairs(threshold,output_type='ndarray')
  ps={(int(i),int(j))for i,j in q};assert len(ps)==len(q);assert all(ang(*r[i],*r[j])<=arc+1e-7 for i,j in ps)
  # Independent blocked spherical-distance computation, exact pair sets.
  independent=set()
  for a in range(0,len(v),256):
   cos=v[a:a+256]@v.T
   for i,j in zip(*np.where(cos>=math.cos(math.radians(arc/3600)))):
    ii=i+a
    if ii<j and ang(*r[ii],*r[j])<=arc:independent.add((int(ii),int(j)))
  assert ps==independent
  touched={i for p in ps for i in p}
  count[str(arc)]={'pairs':len(ps),'targets_with_neighbour':len(touched)};pairs[arc]=ps
 out['geometry'][str(s)]={'nearest_neighbour_arcsec':stats(near),'proximity_descriptive':count,
 'occupied_detector_groups':len({(int(T[s][tic]['Camera']),int(T[s][tic]['CCD']))for tic in ordered}),'occupied_cbv_groups':len({cbv(T[s][tic])for tic in ordered})};allpairs[s]=pairs
out['same_close_pairs_both_sectors']={str(a):len(allpairs[99][a]&allpairs[100][a])for a in (21,42,63,105)}
# Exact bipartite maximum matching, independently check via subset DP.
def match(group):
 left=sorted({group(T[99][t])for t in ordered});right=sorted({group(T[100][t])for t in ordered});l={v:i for i,v in enumerate(left)};r={v:i for i,v in enumerate(right)}
 edges=collections.Counter((l[group(T[99][t])],r[group(T[100][t])])for t in ordered)
 a=np.zeros((len(left),len(right)),dtype=np.int8)
 for i,j in edges:a[i,j]=1
 c=int((maximum_bipartite_matching(csr_matrix(a),perm_type='column')>=0).sum());states={0}
 for i in range(len(left)):
  states=states|{mask|(1<<j)for mask in states for j in range(len(right))if a[i,j]and not mask&(1<<j)}
 assert max(mask.bit_count()for mask in states)==c
 return {'left_groups':len(left),'right_groups':len(right),'edge_types':len(edges),'max_group_disjoint_pairs':c,'max_left_load':max(sum(n for (i,j),n in edges.items()if i==k)for k in range(len(left))),'max_right_load':max(sum(n for (i,j),n in edges.items()if j==k)for k in range(len(right)))}
out['detector_design']=match(lambda r:(int(r['Camera']),int(r['CCD'])));out['shared_cbv_design']=match(cbv)
# Conditional statistical design only; no assumed actual independence.
m=out['shared_cbv_design']['max_group_disjoint_pairs'];out['hypothetical_zero_exceedance_upper_97p5_for_group_disjoint_max']=1-.025**(1/m);out['no_independence_inferred']=True
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
