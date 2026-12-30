"""Whole public sector S109 only; preserve native identity and separate precision/TCE history from physical null."""
from pathlib import Path
import json,hashlib,csv,io,re,collections,statistics,sqlite3
from decimal import Decimal as D,InvalidOperation
P=Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();a=json.loads((P/'ACQUISITION.json').read_bytes());assert H(raw)==a['plan_sha256']
f={}
for r in a['receipts']:
 if r['outcome']!='PUBLIC_INDEX_BYTES_RETAINED':continue
 b=(P/f"{r['label']}.txt").read_bytes();assert H(b)==r['sha256'] and r['http']==200 and len(b)==r['bytes'];f[r['label']]=b
assert set(f)=={'planned','LC','TP','CDPP','TCE'}
def table(label):
 b=f[label];ls=b.decode('utf-8-sig').splitlines();r=csv.DictReader(x for x in ls if not x.startswith('#')and x.strip());r.fieldnames=[x.strip()for x in r.fieldnames];return ls,list(r)
def idint(x):
 assert re.fullmatch(r'[1-9]\d*',x.strip());return int(x)
def positive(x):
 try:d=D(x.strip());return d if d.is_finite()and d>0 else None
 except(InvalidOperation,AttributeError):return None
ls,pl=table('planned');assert any('sector 109' in s for s in ls[:5]);planned={}
for r in pl:
 t=idint(r['TICID']);assert t not in planned;cam=int(r['Camera']);ccd=int(r['CCD']);assert 1<=cam<=4 and 1<=ccd<=4;planned[t]=(cam,ccd)
def native(label):
 kind=label.lower();pat=re.compile(r'curl -C - -L -o (tess\d{13}-s0109-(\d{16})-\d{4}-s_'+kind+r'\.fits) https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1')
 ls=f[label].decode('ascii').splitlines();assert ls[0]=='#!/bin/sh' and len(ls)>1
 rows=collections.defaultdict(set);n=0;duplicates=0
 for line in ls[1:]:
  m=pat.fullmatch(line);assert m;t=int(m[2]);assert t>0;n+=1;stem=m[1].removesuffix('_'+kind+'.fits');duplicates+=stem in rows[t];rows[t].add(stem)
 return rows,n,duplicates
lc,nl,dl=native('LC');tp,nt,dt=native('TP')
unique_lc={t for t,v in lc.items()if len(v)==1};unique_tp={t for t,v in tp.items()if len(v)==1}
exact={t for t in unique_lc&unique_tp if lc[t]==tp[t]};j=exact&planned.keys()
ls,pp=table('CDPP');assert any('Sector: 109;'in x and 'Native Cadence: 2-min;'in x for x in ls[:4])
fields=[k for k in pp[0] if k.startswith('rrmscdpp')];assert len(fields)==15
cdpp={}
for r in pp:
 t=idint(r['ticid']);assert t not in cdpp;cdpp[t]={k:positive(r[k])for k in fields}
ls,tc=table('TCE');assert any('Sectors = s0109-s0109'in x for x in ls[:6]);ids=set();events=collections.Counter()
for r in tc:
 t=idint(r['ticid']);assert r['tceid'] not in ids and r['tceid'].strip();ids.add(r['tceid']);events[t]+=1
base=j&cdpp.keys();has=base&events.keys();no=base-events.keys()
# All IDs are public source metadata; independently recheck counts with SQL and only emit aggregates.
db=sqlite3.connect(':memory:');db.executescript('create table p(t integer primary key);create table lc(t integer,stem text,primary key(t,stem));create table tp(t integer,stem text,primary key(t,stem));create table d(t integer primary key);create table e(t integer primary key,n integer);')
db.executemany('insert into p values(?)',[(t,)for t in planned]);db.executemany('insert into lc values(?,?)',[(t,s)for t,ss in lc.items()for s in ss]);db.executemany('insert into tp values(?,?)',[(t,s)for t,ss in tp.items()for s in ss]);db.executemany('insert into d values(?)',[(t,)for t in cdpp]);db.executemany('insert into e values(?,?)',events.items())
v='select l.t from lc l join tp r on l.t=r.t and l.stem=r.stem where l.t in(select t from lc group by t having count(*)=1) and l.t in(select t from tp group by t having count(*)=1)'
assert {t for (t,)in db.execute(v)}==exact
assert {t for (t,)in db.execute('select x.t from ('+v+') x join p using(t) join d using(t)')}==base
assert db.execute('select count(*) from ('+v+') x join p using(t) join d using(t) join e using(t)').fetchone()[0]==len(has)
prec={}
for dur in ('rrmscdpp00p5','rrmscdpp01p0','rrmscdpp02p0','rrmscdpp03p0'):
 vv=[cdpp[t][dur] for t in base if cdpp[t][dur]is not None]
 prec[dur]={'finite_positive':len(vv),'missing_or_nonpositive':len(base)-len(vv),'median_ppm':str(statistics.median(vv))if vv else None,'at_or_below_ppm':{str(d):sum(v<=d for v in vv)for d in (50,80,120,300,800)}}
out={'scope':json.loads(raw)['scope'],'input_hashes':{k:H(v)for k,v in f.items()},'planned_targets':len(planned),'native_lc_rows':nl,'native_tp_rows':nt,'native_lc_unique_TICs':len(lc),'native_tp_unique_TICs':len(tp),'native_LC_exact_duplicate_rows':dl,'native_TP_exact_duplicate_rows':dt,'ambiguous_lc_revisions':len(lc)-len(unique_lc),'ambiguous_tp_revisions':len(tp)-len(unique_tp),'same_revision_native_LC_TP':len(exact),'paired_with_planned_detector':len(j),'planned_without_exact_pair':len(planned.keys()-exact),'CDPP_rows':len(cdpp),'CDPP_fields':len(fields),'joined_LC_TP_planned_CDPP':len(base),'CDPP_only_unpaired':len(cdpp.keys()-j),'TCE_rows':len(tc),'distinct_TCE_hosts':len(events),'TCE_hosts_with_exact_LC_TP_CDPP':len(has),'TCE_rows_on_exact_joined_hosts':sum(events[t]for t in has),'joined_hosts_no_selected_historical_TCE':len(no),'historical_noTCE_is_not_null':True,'precision_context':prec,'independent_SQLite_exact_parity':True,'certified_independent_nulls':0,'actual_FITS_bytes_verified':False,'protected_access':False,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))
