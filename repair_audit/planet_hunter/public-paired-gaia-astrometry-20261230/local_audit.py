"""Read retained complete public catalogues only; no protected memberships, no photometry."""
import collections,hashlib,io,json,re,xml.etree.ElementTree as ET,math,csv,ast,mmap
from pathlib import Path
import numpy as np
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();p=(P/'PLAN.json').read_bytes();assert H(p)=='1982d60a6241a3971a6a3dc97f06099a4b7c1e8b41eb07f1a0e0c1b14eea8597';plan=json.loads(p)
b=(R/'public-paired-position-qualification/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json').read_bytes();assert H(b)==plan['source_map_sha256'];a=json.loads(b);assert len(a)==6406;by3={r['dr3'][0]:r['tic']for r in a if len(r['dr3'])==1};by2={r['dr2'][0]:r['tic']for r in a if len(r['dr2'])==1};assert len(by3)==len(by2)==6312
weak=set(json.loads((R/'public-paired-astronomical-qualification/LOCAL_FROZEN_WEAK_50PPM.json').read_bytes()));assert len(weak)==25
raw=(P/'ASTRO.xml').read_bytes();assert (P/'ASTRO.transfer').read_text().startswith('http=500 ');assert H(raw)=='d8e7552cf91c240d2b28537f5eb9d6a4676f401303af68ba21e8e5537d765ec8';assert b'<!DOCTYPE' not in raw.upper();info=ET.fromstring(raw).find('.//{*}INFO');assert info.attrib['value']=='ERROR' and info.attrib['name']=='QUERY_STATUS';assert len(ET.fromstring(raw).findall('.//{*}TABLE'))==0
# Exact source-ID coverage across independently retained complete public catalogue bytes.
results={};matched=set();weakmatched=set()
def match(name,source,rows,wanted):
 unique=set(rows);found=unique&wanted.keys();tics={wanted[g]for g in found};results[name]={'source_sha256':source,'distinct_source_ids':len(unique),'exact_same_release_alias_matches':len(found),'weak_hosts_matched':len(tics&weak)};matched.update(tics);weakmatched.update(tics&weak);return found
f=R/'kepler-gaia-dr2-public/BERGER_DR2.tsv';b=f.read_bytes();assert H(b)=='965f04497293312272c46511510ae474aa2cb019164e053e0462a1d2b270cbca';ls=b.decode().splitlines();i=ls.index('KIC\tGaia\tBin');g=[int(x.split('\t')[1])for x in ls[i+3:]if x.strip()];assert len(g)==177911;match('Berger_public_DR2',H(b),g,by2)
f=R/'kepler-gaia-dr3-public/DR3.tsv';b=f.read_bytes();assert H(b)=='e32570e52b8a45a245f39ee8e688962b633fc6b1c8994ba8585a7f24dbc62087';ls=b.decode().splitlines();i=ls.index('KIC\tGaiaDR3\tTIC\tFlNSS');g=[int(x.split('\t')[1])for x in ls[i+3:]if x.strip()];assert len(g)==196762;match('Godoy_public_DR3',H(b),g,by3)
# FITS exact integer lanes with no protected roster read. DR4 IDs are NOT compared to DR3 IDs across releases.
f=R/'kepler-gaia-dr2-public/kepler_dr3_good.fits';raw3=f.read_bytes();assert H(raw3)=='ce5837a112f3b973e3f67e4b8ca6140a9dabdf92c5c4274d2bac23f927a5a3b0'
def hdr(at):
 d={}
 while 1:
  block=raw3[at:at+2880];assert len(block)==2880;at+=2880
  for j in range(0,2880,80):
   s=block[j:j+80].decode('ascii');key=s[:8].strip()
   if key=='END':return d,at
   if s[8:10]!='= ':continue
   v=s[10:].strip();d[key]=v[1:v.index("'",1)].strip() if v.startswith("'") else v.split('/',1)[0].strip()
h0,pos=hdr(0);h,pos=hdr(pos);N=int(h['NAXIS2']);width=int(h['NAXIS1']);assert h['XTENSION']=='BINTABLE' and N==196762 and int(h['PCOUNT'])==0 and pos+((N*width+2879)//2880)*2880==len(raw3)
col={};offset=0
for j in range(1,int(h['TFIELDS'])+1):
 name=h[f'TTYPE{j}'];m=re.fullmatch(r'(\d*)([AKDEILB])',h[f'TFORM{j}']);assert m;count=int(m.group(1) or 1);code=m.group(2);dt=np.dtype(f'S{count}' if code=='A' else {'K':'>i8','D':'>f8','E':'>f4','I':'>i2','L':'S1','B':'u1'}[code]);assert code=='A' or count==1;col[name]=(offset,dt);offset+=dt.itemsize
assert offset==width;off,dt=col['source_id'];assert dt==np.dtype('>i8');g=np.ndarray((N,),dtype=dt,buffer=raw3,offset=pos+off,strides=(width,));fit=match('Bedell_public_DR3',H(raw3),map(int,g),by3);del raw3
# Prior full public SB2 DR3 rows, overflow-marked but exact 221 observed IDs (descriptive).
f=R/'external-sb2-spectroscopic/public-astrometry/ASTRO.csv';b=f.read_bytes();assert H(b)=='25ba5a33066786b3d130b472869723238d96a1f093f92faa47cdfb4d3314f686';assert b'<!DOCTYPE'not in b.upper() and b'<!ENTITY'not in b.upper();root=ET.fromstring(b);resource=[r for r in root.findall('.//{*}RESOURCE')if r.attrib.get('type')=='results'];assert len(resource)==1;r=resource[0];assert [i.attrib.get('value')for i in r.findall('{*}INFO')if i.attrib.get('name')=='QUERY_STATUS']==['OK','OVERFLOW'];table=r.find('{*}TABLE');cols=[f.attrib['name']for f in table.findall('{*}FIELD')];records={}
for tr in table.findall('.//{*}TR'):
 td=tr.findall('{*}TD');assert len(td)==len(cols);x=dict(zip(cols,(c.text or ''for c in td)));g=int(x['source_id']);assert g not in records;records[g]=x
assert len(records)==221;inside=match('SB2_exact_rows_DR3_overflow_descriptive',H(b),records,by3);assert len(inside)==7
# Reuse prior verified barycentric propagation/finite-difference Jacobian implementation; no private data.
s=(R/'audit_mast_gaia_recovery.py').read_bytes();assert H(s)=='abeb60f29b332cad55bc953b6f70c2a4476022da8f74f5e04c056133c1d7f6a4';funcs=[n for n in ast.parse(s).body if isinstance(n,ast.FunctionDef)and n.name in {'triad','ang','propagate','jac'}];assert len(funcs)==4;m2r=math.pi/(180*3600*1000);Au=977792221.680789;exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_prior_gaia_locator','exec'),globals())
params=['ra','dec','parallax','pmra','pmdec'];gcoords={};motions=[];sigmas=[];pmchecks=[];covok=0
for g in inside:
 x=records[g];assert float(x['ref_epoch'])==2016;v=np.array([float(x[k])for k in params]);err=np.array([float(x[k+'_error'])for k in params]);C=np.eye(5)
 for i in range(5):
  for j in range(i+1,5):C[i,j]=C[j,i]=float(x[params[i]+'_'+params[j]+'_corr'])
 assert np.isfinite(v).all() and np.isfinite(err).all() and (err>0).all() and np.isfinite(C).all() and (abs(C)<=1).all();cov=np.outer(err,err)*C;assert np.min(np.linalg.eigvalsh(cov))>0;covok+=1;ra,de=np.deg2rad(v[:2]);p,pmra,pmdec=v[2:];rv=float(x['radial_velocity'])if x['radial_velocity']else 0.;pred={}
 for ep in (2000,2016,2021,2026):
  st,J=jac(ra,de,p,pmra,pmdec,rv,ep-2016,0.5);co=J@cov@J.T;assert min(np.linalg.eigvalsh(co))>0;pred[ep]=st;sigmas.append(float(np.sqrt(max(np.linalg.eigvalsh(co)))))
 gcoords[by3[g]]=pred;motions.append(float(math.hypot(pmra,pmdec)));pmchecks.append(bool(x['radial_velocity']))
# Nominal planned-coordinate residuals for these public seven, not use creation date as observation epoch.
res=collections.defaultdict(list);seccount=collections.Counter();
def sep(a,b):return float(np.rad2deg(np.arctan2(np.linalg.norm(np.cross(a,b)),np.dot(a,b)))*3600)
for sec in (31,32,33,34,105,106,107,108,109):
 f=R/'public-sector109-complete/planned.txt'if sec==109 else R/f'public-precision-frame/raw/targetlist-S{sec:03d}.csv';data=f.read_bytes();receipt=json.loads((R/f'public-precision-frame/raw/targetlist-S{sec:03d}.json').read_bytes())if sec!=109 else next(x for x in json.loads((R/'public-sector109-complete/ACQUISITION.json').read_bytes())['receipts']if x['label']=='planned');assert H(data)==receipt['sha256']
 for x in csv.DictReader(z for z in data.decode().splitlines()if z.strip()and not z.startswith('#')):
  t=int(x['TICID']);
  if t not in gcoords:continue
  q=triad(*np.deg2rad([float(x['RA']),float(x['Dec'])]))[0];seccount[sec]+=1
  for ep,u in gcoords[t].items():res[ep].append(sep(q,u))
assert all(len(z)==sum(seccount.values())for z in res.values())
# Exact IDs only; no claim of physical independence, no replacement of weak hosts or protected accesses.
print(json.dumps({'scope':'LOCAL_PUBLIC_SAME_RELEASE_ID_COVERAGE_AND_CONDITIONAL_SB2_PROPAGATION_ONLY','new_provider_request':{'http':500,'body_sha256':H(raw),'query_status':'ERROR','rows':0,'retry':False},'public_retained_catalogues':results,'any_matched_public_hosts':len(matched),'any_matched_weak_hosts':len(weakmatched),'weak_hosts_with_astrometry_from_retained_resources':0 if not weakmatched else None,'SB2_covariance_complete':covok,'SB2_measured_radial_velocity':sum(pmchecks),'SB2_proper_motion_mas_per_year':{'min':min(motions),'max':max(motions)},'SB2_conditional_sigma_mas_max_across_epoch_hypotheses':max(sigmas),'SB2_nominal_planned_visits':sum(seccount.values()),'SB2_nominal_residual_arcsec_by_hypothetical_epoch':{ep:{'median':float(np.median(z)),'max':max(z)}for ep,z in res.items()},'planned_epoch_unverified':True,'astrometry_source_overflow_not_certified':True,'protected_access':False,'photometry_downloads':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
