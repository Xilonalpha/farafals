import pathlib,hashlib,json,csv,xml.etree.ElementTree as ET,math,re,datetime as D,collections as C,sqlite3,subprocess
from decimal import Decimal
import numpy as np
P=pathlib.Path(__file__).parent.resolve();R=P.parent;A=R/'public-release-identity-audit';H=lambda b:hashlib.sha256(b).hexdigest()
raw=(A/'ASTRO_RESTORE.raw').read_bytes();assert H(raw)=='926f58c669d4fe5d6fdcdb1bd2f3cb62ea3fffed6a70c134d97619a12f6eb031'
bridge=(A/'LOCAL_PUBLIC_23_BRIDGE_INPUT.json').read_bytes();assert H(bridge)=='c2c24df199b5122ec9bc45606fa931c6f8be010b5cdb69236a20c30cd562533d';bmap={int(x['tic']):int(x['dr3'])for x in json.loads(bridge)};assert len(bmap)==23
weakraw=(R/'LOCAL_RECOVERED_FROZEN_WEAK_50PPM.json').read_bytes();assert H(weakraw)=='9e9faab88c819a44f633f3e8eeebce66434a8e9725c8e84684bd04f58b84f7d2';weak=set(json.loads(weakraw));assert len(weak)==25 and bmap.keys()<=weak
nominal=(R/'public-frame-restoration/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json').read_bytes();assert H(nominal)=='f5801b12985e94bfd90bdce356d689904b279ac16be9678fab3c40079a244dbc'
nom={x['tic']:x for x in json.loads(nominal)};assert len(nom)==6406 and {t for t in weak if len(nom[t]['dr2'])==len(nom[t]['dr3'])==1}==set(bmap)
for rec0 in json.loads(bridge):
 assert [int(z)for z in nom[int(rec0['tic'])]['dr2']]==[int(rec0['dr2'])] and [int(z)for z in nom[int(rec0['tic'])]['dr3']]==[int(rec0['dr3'])]
x=ET.fromstring(raw);tables=[r for r in x.iter()if r.tag.split('}')[-1]=='TABLE'];assert len(tables)==1
fields=[r.attrib['name']for r in tables[0]if r.tag.split('}')[-1]=='FIELD'];rows={}
for tr in tables[0].iter():
 if tr.tag.split('}')[-1]!='TR':continue
 vals=[c.text for c in tr if c.tag.split('}')[-1]=='TD'];assert len(vals)==len(fields)
 d=dict(zip(fields,vals));sid=int(d['source_id']);assert sid not in rows;rows[sid]=d
assert rows.keys()==set(bmap.values()) and len(rows)==23
assert any(e.attrib.get('name')=='QUERY_STATUS'and e.attrib.get('value')=='OVERFLOW'for e in x.iter())
rec=json.loads((P/'CORRECTED_RECOVERY.json').read_bytes());assert len(rec['receipts'])==9 and all(r['matches_prior'] for r in rec['receipts'])
lists={}
for r in rec['receipts']:
 s=r['sector'];raw=(P/f'planned-S{s}.csv').read_bytes();assert H(raw)==r['sha256']
 d={};rd=csv.DictReader(l for l in raw.decode().splitlines()if l.strip()and not l.startswith('#'))
 for v in rd:
  t=int(v['TICID']);assert t not in d;d[t]=v
 lists[s]=d
assert sum(len(v)for v in lists.values())==140869
rep=json.loads((R/'RECOVERY_PLAN.json').read_bytes());cd={}
for r in rep['receipts']:
 s=r['sector'];rb=(R/f'CDPP-S{s}.csv').read_bytes();assert H(rb)==r['sha256'];rd=csv.DictReader(l for l in rb.decode('utf-8-sig').splitlines()if l.strip()and not l.startswith('#'));rd.fieldnames=[v.strip()for v in rd.fieldnames];cd[s]={int(v['ticid'])for v in rd}
pairs=[(t,a,b)for a in (31,32,33,34)for b in (105,106,107,108,109)for t in sorted(weak&cd[a]&cd[b])]
visits={(t,s)for t,a,b in pairs for s in (a,b)};assert len(pairs)==64 and len(visits)==82 and all(t in lists[s]for t,s in visits)
# Fixed official calendar science-span endpoints. 108/109 day-level published MIT sector dates only;
# include whole final calendar day, not assert exact times.
J2000=D.datetime(2000,1,1,12,tzinfo=D.timezone.utc)
def julian(t):return 2000+(t-J2000).total_seconds()/(365.25*86400)
def dt(s):return D.datetime.fromisoformat(s).replace(tzinfo=D.timezone.utc)
windows={}
tps=json.loads((R/'public-tps-adjudication/RESULT.json').read_bytes())
for s in (31,32,33,34,105,106,107):
 f=R/'public-tps-adjudication'/f'DRN-S{s}.pdf';assert H(f.read_bytes())==tps['official_files_verified'][f'DRN-S{s}']['sha256']
 txt=subprocess.check_output(['pdftotext','-layout',str(f),'-']).decode()
 v=re.findall(r'^\s*Orbit \d+[ab]?\s+(?:start|end)\s+(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d)',txt,re.M);assert len(v)>=2
 windows[s]=(julian(dt(v[0])),julian(dt(v[-1])))
windows[108]=(julian(dt('2026-09-07')),julian(dt('2026-10-06')))
windows[109]=(julian(dt('2026-10-05')),julian(dt('2026-11-01')))
MAS=math.pi/(180*3600*1000);AS=MAS*1000;RAD=math.pi/180;AUYR=365.25*86400/149597870.7
def vtri(ra,dec):
 a,d=ra*RAD,dec*RAD;c=math.cos(d);s=math.sin(d)
 return np.array([c*math.cos(a),c*math.sin(a),s]),np.array([-math.sin(a),math.cos(a),0]),np.array([-s*math.cos(a),-s*math.sin(a),c])
def ang(a,b):return math.atan2(np.linalg.norm(np.cross(a,b)),np.dot(a,b))/AS
def num(d,k):return float(d[k]) if d.get(k)not in (None,'','NaN','nan') else None
def model(d):
 ra,de=num(d,'ra'),num(d,'dec');p,pmr,pmd=(num(d,k)for k in ('parallax','pmra','pmdec'));rv=num(d,'radial_velocity');re=num(d,'ref_epoch');assert all(v is not None for v in [ra,de,p,pmr,pmd,re])and re==2016.0
 erv=num(d,'radial_velocity_error')
 vec=np.array([0.,0.,p,pmr,pmd,rv if rv is not None else 0.])
 sig=np.array([num(d,k)for k in ('ra_error','dec_error','parallax_error','pmra_error','pmdec_error')])
 c=np.diag(sig*sig);names=['ra','dec','parallax','pmra','pmdec']
 for i in range(5):
  for j in range(i+1,5):
   corr=num(d,names[i]+'_'+names[j]+'_corr');assert corr is not None and abs(corr)<=1
   c[i,j]=c[j,i]=corr*sig[i]*sig[j]
 assert np.linalg.eigvalsh(c).min()>0
 cov=np.zeros((6,6));cov[:5,:5]=c
 if rv is not None and erv is not None:cov[5,5]=erv*erv
 return ra,de,re,vec,cov,rv is not None,p>0
def coeff(m,z=None):
 ra,de,re,x,c,rv,pers=m
 x=x.copy()if z is None else z
 a=ra+x[0]/3600000/math.cos(de*RAD);d=de+x[1]/3600000
 u,e,n=vtri(a,d);mu=MAS*(x[3]*e+x[4]*n)
 if pers:mu+= (x[5]*AUYR*x[2]*MAS)*u
 return u,mu
def at(m,t,z=None):
 u,v=coeff(m,z);a=u+(t-m[2])*v;return a/np.linalg.norm(a)
def cell(v):
 ra,de=Decimal(v['RA']),Decimal(v['Dec']);w=lambda n:float(Decimal(5).scaleb(n.as_tuple().exponent-1))
 return float(ra),float(de),w(ra),w(de)
def coord(a):return math.degrees(math.atan2(a[1],a[0]))%360,math.degrees(math.atan2(a[2],math.hypot(a[0],a[1])))
def in_cell(m,t,c):
 a,d=coord(at(m,t));r,dec,wr,wd=c
 return abs((a-r+180)%360-180)<=wr+2e-12 and abs(d-dec)<=wd+2e-12
def intervals(m,c):
 u,v=coeff(m);ra,de,wr,wd=c
 roots=[1990.,2035.]
 for a in (ra-wr,ra+wr):
  q=np.array([math.sin(a*RAD),-math.cos(a*RAD),0]);den=np.dot(q,v)
  if den:
   t=m[2]-np.dot(q,u)/den
   if 1990<t<2035:roots.append(t)
 for d in (de-wd,de+wd):
  sin2=math.sin(d*RAD)**2
  poly=[v[2]**2-sin2*np.dot(v,v),2*(u[2]*v[2]-sin2*np.dot(u,v)),u[2]**2-sin2*np.dot(u,u)]
  for z in np.roots(poly):
   if abs(z.imag)<1e-8:
    t=m[2]+z.real
    if 1990<t<2035:roots.append(float(t))
 roots=sorted(set(roots));out=[]
 for a,b in zip(roots,roots[1:]):
  if in_cell(m,(a+b)/2,c):out.append([a,b])
 # parity on independent fixed grid: direct spherical containment vs partition membership
 for t in np.linspace(1990,2035,451):
  assert in_cell(m,t,c)==any(a-1e-10<=t<=b+1e-10 for a,b in out)
 return out
def overlap(intervals,w):return any(max(a,w[0])<=min(b,w[1]) for a,b in intervals)
def tangent(m,t,z):
 u,e,n=vtri(m[0],m[1]);r=at(m,t,z);return np.array([math.atan2(np.dot(r,e),np.dot(r,u)),math.atan2(np.dot(r,n),np.dot(r,u))])/MAS
def j(m,t,step):
 z=m[3];cols=[]
 for i,h in enumerate(np.array([.1,.1,.02,.1,.1,.1])*step):
  a=z.copy();b=z.copy();a[i]+=h;b[i]-=h;cols.append((tangent(m,t,a)-tangent(m,t,b))/(2*h))
 return np.column_stack(cols)
models={t:model(rows[sid])for t,sid in bmap.items()}
vv=[];data={}
for t,s in sorted(visits):
 if t not in models:continue
 m=models[t];c=cell(lists[s][t]);inter=intervals(m,c);w=windows[s];mid=sum(w)/2
 info={'cell_interval':bool(inter),'window_overlap':overlap(inter,w),'mid_in_cell':in_cell(m,mid,c),'J2000':in_cell(m,2000,c),'J2015_5':in_cell(m,2015.5,c),'J2016':in_cell(m,2016,c),'cell_width_arcsec_max':max(c[2:])*3600,'midpoint_resid_arcsec':ang(vtri(c[0],c[1])[0],at(m,mid)),'interval_total_years':sum(b-a for a,b in inter)}
 vv.append(info);data[t,s]=(m,c,mid,inter)
assert len(vv)==74
pp=[]
for t,a,b in pairs:
 if t not in models:continue
 m,ca,ta,ia=data[t,a];_,cb,tb,ib=data[t,b]
 obs=ang(vtri(*ca[:2])[0],vtri(*cb[:2])[0]);pred=ang(at(m,ta),at(m,tb));ja=j(m,ta,1);jb=j(m,tb,1);ja2=j(m,ta,.5);jb2=j(m,tb,.5)
 maxjac=float(max(np.max(abs(ja-ja2)),np.max(abs(jb-jb2))))
 assert maxjac<2e-4 # numerical derivative agreement, not scientific threshold
 cov=m[4];shared=(jb-ja)@cov@(jb-ja).T;approx=ja@cov@ja.T+jb@cov@jb.T
 eig=np.linalg.eigvalsh(shared);eig2=np.linalg.eigvalsh(approx);assert eig.min()>=-1e-9 and eig2.min()>=0
 si=math.sqrt(max(eig.max(),0));sn=math.sqrt(eig2.max())
 pp.append({'observed_sep_arcsec':obs,'nominal_midpoint_sep_arcsec':pred,'absolute_sep_difference_arcsec':abs(obs-pred),'joint_covariance_sigma_max_mas':si,'naive_independent_sigma_max_mas':sn,'shared_to_naive_sigma_ratio':si/sn,'both_windows_have_rounding_compatible_epoch':overlap(ia,windows[a])and overlap(ib,windows[b]),'max_jacobian_step_halving_abs_error':maxjac})
assert len(pp)==56
# The largest nominal positional discrepancy was observed in the previous audit, not a new selected cohort.
largest=max(pp,key=lambda a:a['observed_sep_arcsec'])
sql=sqlite3.connect(':memory:');sql.execute('create table v(t integer,s integer,primary key(t,s))');sql.executemany('insert into v values(?,?)',data);assert sql.execute('select count(*) from v').fetchone()[0]==len(vv)
summ={'visits':len(vv),'missing_astrometry_visits':len(visits)-len(vv),'pairs':len(pp),'missing_astrometry_pairs':len(pairs)-len(pp),'full_rounding_interval_nonempty':sum(v['cell_interval']for v in vv),'rounded_cell_intersects_documented_sector_window':sum(v['window_overlap']for v in vv),'midpoint_inside_rounding_cell':sum(v['mid_in_cell']for v in vv),'J2000_inside':sum(v['J2000']for v in vv),'J2015_5_inside':sum(v['J2015_5']for v in vv),'J2016_inside':sum(v['J2016']for v in vv),'median_interval_length_years':float(np.median([v['interval_total_years']for v in vv])),'both_pair_sector_windows_compatible':sum(v['both_windows_have_rounding_compatible_epoch']for v in pp),'median_shared_to_naive_epoch_covariance_sigma_ratio':float(np.median([v['shared_to_naive_sigma_ratio']for v in pp])),'minimum_shared_to_naive_epoch_covariance_sigma_ratio':min(v['shared_to_naive_sigma_ratio']for v in pp),'maximum_shared_to_naive_epoch_covariance_sigma_ratio':max(v['shared_to_naive_sigma_ratio']for v in pp),'maximum_jacobian_step_halving_abs_error':max(v['max_jacobian_step_halving_abs_error']for v in pp),'previous_largest_discrepancy_pair':largest}
print(json.dumps({'scope':'conditional rounding cell and shared-covariance diagnostic, no source admission','plan_sha256':H((P/'ROUNDING_PLAN.json').read_bytes()),'source_rows':23,'fixed_weak_hosts':25,'exact_original_public_lists_restored':9,'source_RV_available':sum(m[5]for m in models.values()),'positive_parallax':sum(m[6]for m in models.values()),'summary':summ,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
