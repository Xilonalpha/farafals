"""Public CAOM provenance join against all historic native index shards; no FITS."""
import collections,gzip,hashlib,json,pathlib,re,sqlite3,math
import numpy as np
from scipy.optimize import milp,linprog,Bounds,LinearConstraint
from scipy.sparse import csc_matrix
P=pathlib.Path(__file__).parent;R=P.parent.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'PUBLIC_CATALOG_ALL_221.txt').read_bytes();assert H(raw)=='9272e6a7029ab659ed2165948efda8f83699338c1b65f18d529a702066053fe2';ids=set(map(int,raw.splitlines()))
fr=(P.parent/'LOCAL_FROZEN_SB2_FRAME.json').read_bytes();assert H(fr)=='b9179a6fde4cc0135fc4157742769ba2d93c9d736cbf3d688ea68588a8483977';frozen={r['tic']:r for r in json.loads(fr)};assert len(frozen)==135
q=(P/'CAOM_RESPONSE.json').read_bytes();assert H(q)=='030a8b030f157c17f1355d9d6f262354de06f1b3d692307ebd89bebeb4e42196' and (P/'CAOM_TRANSFER.txt').read_text().startswith('http=200 ')
x=json.loads(q);a=x['paging'];assert x['status']=='COMPLETE'and a['page']==1 and a['pagesFiltered']==1 and a['rows']==a['rowsFiltered']==a['rowsTotal']==len(x['data'])==1757
fields={'obsid','obs_collection','provenance_name','dataproduct_type','project','t_exptime','t_min','target_name','t_max','obs_id'};assert {f['name']for f in x['fields']}==fields
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-(s|a_fast)')
joint=re.compile(r'tess\d{13}-s(\d{4})-s(\d{4})-(\d{16})')
data={};native120=collections.defaultdict(list);counts=collections.Counter();kinds=collections.Counter()
for row in x['data']:
 assert set(row)==fields and row['provenance_name']=='SPOC' and row['obs_collection']==row['project']=='TESS'and row['dataproduct_type']=='timeseries'
 m=pat.fullmatch(row['obs_id']);j=joint.fullmatch(row['obs_id'])
 if m:
  sec,tic=map(int,m.groups()[:2]);kind='native120'if m.group(3)=='s'else 'native20';assert row['t_exptime']==(120 if kind=='native120'else 20)
 else:
  assert j;sec,end,tic=map(int,j.groups());assert end>=sec and row['t_exptime']==120;kind='multisector_DV'
 assert int(row['target_name'].removeprefix('TIC '))==tic and tic in ids and sec>0
 assert type(row['obsid'])is int and row['obsid']>0 and row['obsid']not in data;lo,hi=row['t_min'],row['t_max'];assert math.isfinite(lo)and math.isfinite(hi)and lo<hi
 exp=row['t_exptime'];assert exp in (20,120);counts[str(exp)]+=1;kinds[kind]+=1
 data[row['obsid']]=(tic,sec,exp,row['obs_id'],lo,hi,kind)
 if kind=='native120':native120[tic,sec].append((row['obs_id']+'_lc.fits',row['obsid'],lo,hi))
acq=(R/'public-precision-frame/NATIVE_FRAME_ACQUISITION.json').read_bytes();assert H(acq)=='b902bf8a18b182dd8822dbf551a250a7b08b47bde445e6086f73815632cf94f4';ac=json.loads(acq);assert ac['verified']==100 and not ac['protected_roster_access']
pat2=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');idx=collections.defaultdict(set)
for e in ac['all_receipts']:
 b=(R/'public-precision-frame/native-index-raw'/e['name']).read_bytes();assert H(b)==e['sha256'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==e['expected_git_sha']
 for l in gzip.decompress(b).decode().splitlines():
  m=pat2.fullmatch(l);assert m;s,t=map(int,m.groups())
  if t in ids:idx[t,s].add(l)
assert len(idx)==1159
def classify(keys):
 c=collections.Counter()
 for k in keys:
  ci=native120.get(k,[]);ii=idx[k];exact=[n for n in ci if n[0]in ii]
  c['historic_target_sector_rows']+=1
  if len(ci)>1 or len(ii)>1:c['ambiguous_multiple_versions']+=1
  if not ci:c['CAOM_absent']+=1
  elif len(exact)==1 and len(ci)==len(ii)==1:c['exact_unique_match']+=1
  else:c['present_no_unique_filename_match']+=1
 return dict(c)
allstatus=classify(idx);fstatus=classify([k for k in idx if k[0] in frozen]);valid={k for k,i in idx.items()if len(i)==len(native120.get(k,[]))==1 and next(iter(i))==native120[k][0][0]}
local=[]
for t,r in sorted(frozen.items()):
 geom=[g for g in r['planned_geometry']if (t,g[0])in valid]
 if any(g[0]<=54 for g in geom)and any(g[0]>54 for g in geom):local.append(dict(tic=t,geometry=geom))
# Geometry witness, no selection based on observed scores. Exact verified index/CAOM rows only.
triples=sorted((r['tic'],tuple(a),tuple(b))for r in local for a in r['geometry']for b in r['geometry']if a[0]<=54<b[0]);assert len(triples)==len(set(triples))
nodes=sorted({('H',t)for t,a,b in triples}|{('A',a)for t,a,b in triples}|{('B',b)for t,a,b in triples});index={k:i for i,k in enumerate(nodes)};rr=[];cc=[];ids3=[]
for j,(t,a,b) in enumerate(triples):
 k=[index['H',t],index['A',a],index['B',b]];rr.extend(k);cc.extend([j,j,j]);ids3.append(k)
A=csc_matrix((np.ones(len(rr)),(rr,cc)),shape=(len(nodes),len(triples)))
m=milp(-np.ones(len(triples)),integrality=np.ones(len(triples)),bounds=Bounds(0,1),constraints=LinearConstraint(A,np.zeros(len(nodes)),np.ones(len(nodes))),options={'time_limit':30,'mip_rel_gap':0.0})
assert m.x is not None;b=np.rint(m.x).astype(int);assert np.max(abs(m.x-b))<1e-5 and (A@b<=1).all() and (b>=0).all() and (b<=1).all();val=int(b.sum())
sol=linprog(-np.ones(len(triples)),A_ub=A,b_ub=np.ones(len(nodes)),bounds=(0,None),method='highs',options={'time_limit':10});assert sol.success;D=1000000;w=np.ceil(np.maximum(0,-sol.ineqlin.marginals)*D).astype(np.int64)
for a,c,d in ids3:
 deficit=D-int(w[a]+w[c]+w[d])
 if deficit>0:w[a]+=deficit
assert (w>=0).all() and all(int(w[a]+w[c]+w[d])>=D for a,c,d in ids3);num=int(w.sum());upper=num//D
# Seal exact public observation witness; does not release a scientific cohort or select a private target.
rec=[]
for j,(t,g,h)in enumerate(triples):
 if not b[j]:continue
 rr=[]
 for z in (g,h):
  file,obsid,lo,hi=native120[t,z[0]][0];rr.append(dict(sector=z[0],camera=z[1],ccd=z[2],file_name=file,obsid=obsid,t_min=lo,t_max=hi))
 rec.append(dict(tic=t,visits=rr))
assert len(rec)==val
rb=json.dumps(rec,sort_keys=True,separators=(',',':')).encode();(P/'LOCAL_OBSERVATION_WITNESS.json').write_bytes(rb)
# Independent SQLite identity and file-name join. No coordinates/results/protected input.
db=sqlite3.connect(':memory:');db.executescript('create table i(t integer,s integer,f text,primary key(t,s,f));create table c(id integer primary key,t integer,s integer,f text,exp integer);')
db.executemany('insert into i values (?,?,?)',[(t,s,f)for (t,s),v in idx.items()for f in v]);db.executemany('insert into c values (?,?,?,?,?)',[(id,t,s,f+'_lc.fits',e)for id,(t,s,e,f,lo,hi,kind)in data.items() if kind=='native120'])
svalid=set(db.execute('select i.t,i.s from i join c on i.t=c.t and i.s=c.s and i.f=c.f where c.exp=120 and (select count(*) from c c2 where c2.t=i.t and c2.s=i.s and c2.exp=120)=1 and (select count(*) from i i2 where i2.t=i.t and i2.s=i.s)=1'));assert svalid==valid
out=dict(scope='PUBLIC_CAOM_METADATA_ONLY_NOT_ORIGINAL_FITS_OR_INDEPENDENCE',source_sha256=H(q),frozen_frame_sha256=H(fr),native_index_acquisition_sha256=H(acq),CAOM_total=len(data),CAOM_unique_hosts=len({r[0]for r in data.values()}),CAOM_exposure_counts=dict(counts),CAOM_observation_kinds=dict(kinds),CAOM_120_target_sector_rows=len(native120),CAOM_120_hosts=len({t for t,s in native120}),CAOM_120_sectors_range=[min(s for t,s in native120),max(s for t,s in native120)],CAOM_120_target_sector_rows_after_100=sum(s>100 for t,s in native120),CAOM_120_target_sector_multi_versions=sum(len(v)>1 for v in native120.values()),CAOM_120_before_101_not_in_historic_index=sum(s<=100 and(t,s)not in idx for t,s in native120),whole_catalog_index_status=allstatus,frozen_frame_index_status=fstatus,hosts_with_verified_metadata_both_halves=len(local),geometry_triples=len(triples),verified_feasible=val,rational_upper=upper,rational_dual_numerator=num,denominator=D,exact_maximum=upper==val,witness_sha256=H(rb),independent_sqlite_parity=True,protected_access=False,photometry_access=False,physical_independence_certified=False,cohort_released_for_FITS=False,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True))
