"""Public-only spectroscopic truth event and native index feasibility, not a null/FPP calibration."""
import ast,collections,csv,decimal,gzip,hashlib,io,json,math,pathlib,re,sqlite3
from fractions import Fraction as F
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();D=decimal.Decimal
pins={'table2.txt':'2768f92accbd26b58de424435f5c8dd4e100cf271a899e474fb112a7b0a035ac','table3.txt':'7d9b949d13a2a95ba4ec8d13120f6636e5df0e4c164f0968bac169bc18a25f1a','../public-precision-frame/NATIVE_FRAME_ACQUISITION.json':'b902bf8a18b182dd8822dbf551a250a7b08b47bde445e6086f73815632cf94f4','../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json':'8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0','../public-s99-s100-tce/S99.csv':'1ee422f5bd1afb047cd1f49d92d59ebb6d924cad4444d476b5b64f486eea56ef','../public-s99-s100-tce/S100.csv':'89d79839b0841ad2aaf449662e6f9663b72ffae2259e1be733149cadad9bebbf','../public-precision-frame/analyse.py':'b63d18ba715042271ea330d7b4d995d3cdbcae616e84417b15e3f7eff2a1c315'}
def read(f): b=(P/f).read_bytes();assert H(b)==pins[f],f;return b
def table(f):
 text=read(f).decode('utf-8');lines=text.splitlines()
 a=[x for x in lines if re.fullmatch(r'-{20,}',x.strip())];assert len(a)>=3
 fields=[];rows=[]
 for line in lines:
  m=re.match(r'^\s*(\d+)\s*-\s*(\d+)\s+([AIF]\d+(?:\.\d+)?)\s+\S+\s+(\S+)',line)
  if m:lo,hi,fmt,key=m.groups();fields.append((int(lo)-1,int(hi),fmt[0],key))
 assert len(fields)>10 and len(set(k for _,_,_,k in fields))==len(fields)
 for line in lines:
  if len(line)<fields[-1][1] or not re.fullmatch(r'\s*\d+',line[:9]):continue
  q={}
  for lo,hi,kind,key in fields:
   v=line[lo:hi].strip();q[key]=(int(v) if kind=='I' else D(v)if kind=='F'else v)if v else None
  rows.append(q)
 return rows
a=table('table2.txt');b=table('table3.txt');assert len(a)==221 and len(b)==44
by={x['TIC']:x for x in a};assert len(by)==221 and len(set(x['GaiaDR3']for x in a))==221
activity={x['TIC']:x for x in b};assert len(activity)==44 and activity.keys()<=by.keys()
for x in a:assert x['TIC']>0 and x['GaiaDR3']>0 and x['Porb']>0 and x['T0']>2457000 and x['e_T0']>0 and 0<=x['e']<1 and x['M1']>0 and x['M2']>0 and x['R1']>0 and x['R2']>0 and 0<x['i']<=180 and x['a']>0 and x['flag'] in (0,1)
# Validate original whole native-index shards, streaming only the external public SB2 rows.
acq=json.loads(read('../public-precision-frame/NATIVE_FRAME_ACQUISITION.json'));assert acq['requested']==acq['verified']==100 and not acq['protected_roster_access']
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');vis=collections.defaultdict(dict);total=0
for q in acq['all_receipts']:
 raw=(R/'public-precision-frame/native-index-raw'/q['name']).read_bytes();assert H(raw)==q['sha256'] and len(raw)==q['bytes'] and hashlib.sha1(f'blob {len(raw)}\0'.encode()+raw).hexdigest()==q['expected_git_sha']
 for line in gzip.decompress(raw).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups());total+=1
  if t in by:vis[t].setdefault(s,set()).add(line)
# Reuse exact public sector/camera/CCD parser, not private roster.
ss=read('../public-precision-frame/analyse.py');funcs=[x for x in ast.parse(ss.decode()).body if isinstance(x,ast.FunctionDef)and x.name in ('safe_file','lines','integer','tl_parse')];assert len(funcs)==4
p=R/'public-precision-frame';d=p/'raw';exec(compile(ast.Module(body=funcs,type_ignores=[]),'exact_public_functions','exec'),globals())
geom=collections.defaultdict(set);planned_available=0;geometry_conflicts=0
for s in sorted({s for v in vis.values()for s in v}):
 raw,receipt=safe_file('targetlist',s)
 if raw is None:continue
 planned_available+=1;rows,n,bad=tl_parse(raw,s);assert bad==0
 for t,v in vis.items():
  if s not in v:continue
  if len(v[s])==1 and len(rows.get(t,[]))==1 and None not in rows[t]:geom[t].add(next(iter(rows[t])))
  else:geometry_conflicts+=1
# No selection by Hunter score or event recovery. A and B geometry is only a potential observation pairing.
eligible=[t for t in sorted(by)if len(geom[t])>=2];cross=[t for t in eligible if any(g[0]<=54 for g in geom[t])and any(g[0]>54 for g in geom[t])]
# Fixed whole public input, blinded to private populations. Local witness retained only for potential later scoped check.
roster=[dict(tic=t,gaia_dr3=by[t]['GaiaDR3'],planned_geometry=sorted(geom[t]))for t in cross];rb=json.dumps(roster,sort_keys=True,separators=(',',':')).encode();(P/'LOCAL_PUBLIC_CROSS_ERA_FRAME.json').write_bytes(rb)
# Exact public nominal Gaia join only, not a protected membership check.
mp={q['requested_tic']:q for q in json.loads(read('../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json'))};both=by.keys()&mp.keys()
alias=collections.Counter()
for t in both:
 v=mp[t]['dr3'];alias['exact_DR3'if v==[by[t]['GaiaDR3']]else 'missing_DR3'if not v else 'conflict_DR3']+=1
mismatch=collections.Counter();tce_counts={};event_rows=[]
for s in (99,100):
 q=read(f'../public-s99-s100-tce/S{s}.csv').decode().splitlines();assert q[1].strip()=='#Mission = TESS'and q[3].strip()==f'#Sectors = s{s:04d}-s{s:04d}'
 allrows=list(csv.DictReader(x for x in q if x.strip()and not x.startswith('#')));events=[x for x in allrows if int(x['ticid']) in by];assert len(set((x['ticid'],x['tce_plnt_num'])for x in allrows))==len(allrows)
 tce_counts[str(s)]={'rows':len(allrows),'matched_rows':len(events),'matched_hosts':len(set(x['ticid']for x in events))}
 for x in events:
  t=int(x['ticid']);ep=by[t]['T0'];per=by[t]['Porb'];p0=D(x['tce_period']);t0=D(x['tce_time0']);assert p0>0 and abs(t0-D(x['tce_time0bt'])-D(2457000))<D('.00001')
  # Descriptive period errors, not an association verdict: harmonics can be physically real EB aliases.
  ratios={str(k):float(abs(p0/(per*k)-1))for k in (D('.5'),D(1),D(2))}
  # Fractional phase residual in orbital cycles, ephemeris uncertainty incomplete (P error absent).
  phase=(t0-ep)/per;phase-=phase.to_integral_value(rounding=decimal.ROUND_HALF_EVEN)
  event_rows.append(dict(sector=s,period_error_ratios=ratios,absolute_primary_phase_difference=float(abs(phase)),reference_epoch_error_days=float(by[t]['e_T0']),catalogue_period_error_available=False))
# Kepler-law internal consistency, not independent RV remeasurement. Nominal IAU solar radius / GM.
errs=[float(((D(2)*D(str(math.pi))/(x['Porb']*D(86400)))**2*(x['a']*D('6.957e8'))**3/D('1.3271244e20'))/(x['M1']+x['M2'])-1)for x in a]
flags=collections.Counter(str(x['flag'])for x in a);age=sum(x['chi2_min']>100 for x in a);third=sum(x['l3'] is not None for x in a)
# Independent SQLite counts on the exact integer IDs and distinct sectors.
db=sqlite3.connect(':memory:');db.executescript('create table binary(t integer primary key,g integer unique);create table native(t integer,s integer,primary key(t,s));create table geometry(t integer,s integer,c integer,d integer,primary key(t,s,c,d));create table nominal(t integer primary key,g integer);')
db.executemany('insert into binary values (?,?)',[(t,x['GaiaDR3'])for t,x in by.items()]);db.executemany('insert into native values (?,?)',[(t,s)for t,v in vis.items()for s in v]);db.executemany('insert into geometry values (?,?,?,?)',[(t,*g)for t,v in geom.items()for g in v]);db.executemany('insert into nominal values (?,?)',[(t,q['dr3'][0] if len(q['dr3'])==1 else None)for t,q in mp.items()])
assert db.execute('select count(*) from binary').fetchone()[0]==len(by)
assert db.execute('select count(*) from (select t from native group by t having count(*)>=2)').fetchone()[0]==sum(len(v)>=2 for v in vis.values())
assert db.execute('select count(*) from (select t from geometry group by t having min(s)<=54 and max(s)>54)').fetchone()[0]==len(cross)
assert db.execute('select count(*) from binary join nominal using(t) where binary.g=nominal.g').fetchone()[0]==alias['exact_DR3']
out=dict(scope='PUBLIC_SPECTROSCOPIC_BINARY_EVENT_CHALLENGE_NOT_HOST_NULL_OR_FPP',pins=pins,table2_rows=len(a),unique_TICs=len(by),unique_Gaia_DR3=len(set(x['GaiaDR3']for x in a)),period_days_range=[float(min(x['Porb']for x in a)),float(max(x['Porb']for x in a))],period_uncertainties_present=0,epoch_uncertainties_present=221,quality_flags=dict(flags),age_unreliable=age,third_light_fitted=third,table3_rows=len(b),activity_lower_limit=sum(x['l_tauAR']=='1' for x in b),kepler_mass_relative_absolute_error_median=float(np.median(np.abs(errs))),kepler_mass_relative_absolute_error_max=float(max(map(abs,errs))),public_native_records_checked=total,native_index_shards=100,native_hosts=sum(bool(v)for v in vis.values()),native_multisector_hosts=sum(len(v)>=2 for v in vis.values()),native_target_sector_instances=sum(len(v)for v in vis.values()),planned_available_sectors=planned_available,geometry_conflicts_or_missing=geometry_conflicts,geometry_multiple_sector_hosts=len(eligible),geometry_cross_era_hosts=len(cross),public_cross_era_frame_sha256=H(rb),public_s99_s100_exact_tic_matches=len(both),public_s99_s100_DR3_join=dict(alias),public_tce=tce_counts,public_event_descriptive=event_rows,independent_sqlite_parity=True,protected_access=False,photometry_access=False,certified_independent_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
