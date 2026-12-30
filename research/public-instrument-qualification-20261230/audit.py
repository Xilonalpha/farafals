from pathlib import Path
import collections as C,csv,json,hashlib,subprocess,re,sqlite3
from fractions import Fraction as F
P=Path(__file__).parent.resolve();R=P.parent;T=R/'public-tps-adjudication';H=lambda b:hashlib.sha256(b).hexdigest()
prior=json.loads((R/'RECOVERY_PLAN.json').read_bytes());tps=json.loads((T/'RESULT.json').read_bytes())
assert H((T/'RESULT.json').read_bytes())=='ddfc897725f79d72012d58c6938a8dc562e721dce71a98d19d5b4b13195841ec'
flags={};regime={}
def parse_ids(x):return {int(t)for t in re.findall(r'\b\d{6,10}\b',x)}
def group(pat,t,expected):
 v=re.search(pat,t,re.I|re.S)
 assert v,pat
 ids=parse_ids(v.group(1));assert len(ids)==expected,(pat,len(ids),expected)
 return ids
for s in (31,32,33,34,105,106,107):
 f=T/f'DRN-S{s}.pdf';assert H(f.read_bytes())==tps['official_files_verified'][f'DRN-S{s}']['sha256']
 text=subprocess.check_output(['pdftotext','-layout',str(f),'-']).decode();plain=re.sub(r'\s+',' ',text)
 # read only the Individual Targets section. For early prose, each group explicitly refers to target IDs;
 # the bright contaminating source (S31) is not misclassified as the affected target.
 if s<100:
  sec=text.split('Notes on Individual Targets',1)[1]
  sec=sec.split('Spacecraft Pointing and Momentum dumps',1)[0].split('Spacecraft Pointing and Momentum Dumps',1)[0]
  bright=group(r'The affected TIC IDs are\s+(.*?)\.',sec,{31:4,32:6,33:9,34:7}[s])
  no=bright.copy();warnings={}
  warnings['COMPARABLY_BRIGHT_BLEND']=group(r'(?:Twelve|Three|Eight) target stars \((.*?)\) are blended',sec,{31:12,32:3,33:8,34:8}[s])
  if s==31:no|=group(r'One target star \((.*?),\s*Tmag.*?\) lies within the same pixel',sec,1)
  if s==32:
   no|=group(r'Two target stars \((.*?)\) lie within the same pixel',sec,2)
   warnings['BLEED_TRAIL']=group(r'One star \((.*?)\) is close enough',sec,1)
  if s in (32,33):warnings['DISJOINT_BRIGHT_NEIGHBOUR_APERTURE']=group(r'Four target stars \((.*?)\) are closely blended',sec,4)
  warn=set().union(*warnings.values());flags[s]={'no':no,'warn':warn,'categories':warnings,'20s_not_analyzed':True}
 else:
  block=text.split('Table 2: TIC IDs for targets without light curves and photometric aperture warnings',1)[1].split('1.2    Spacecraft',1)[0]
  rows=block.splitlines();hdr=next(l for l in rows if re.search(r'2-minute\s+20-second\s+2-minute\s+20-second',l));starts=[m.start() for m in re.finditer(r'2-minute|20-second',hdr)];assert len(starts)==4
  centers=[(m.start()+m.end())/2 for m in re.finditer(r'2-minute|20-second',hdr)]
  cols=[set()for _ in range(4)]
  for l in rows[rows.index(hdr)+1:]:
   if not l.strip():continue
   matches=list(re.finditer(r'\b\d{6,10}\b',l))
   for m in matches:
    pos=(m.start()+m.end())/2;ind=min(range(4),key=lambda j:abs(pos-centers[j]));assert abs(pos-centers[ind])<5
    cols[ind].add(int(m.group()))
  assert [len(x)for x in cols]=={105:[4,1,4,2],106:[4,2,2,1],107:[2,1,4,2]}[s],(s,[len(x)for x in cols])
  flags[s]={'no':cols[0],'warn':cols[2],'categories':{'APERTURE_DISCONTINUOUS_OR_CLIPPED':cols[2]},'20s_not_analyzed':True}
 if s in (106,107):
  assert 'ACS 5.11' in plain and 'trigger erroneous TCEs in TPS' in plain and 'QUALITY bit 8' in plain
  # The exact manual-flag day counts are stated in the original PDFs. The S107 page break splits the sentence.
  collected=F('25.43' if s==106 else '28.07');manual=F('3.39' if s==106 else '2.03')
  assert f'{float(collected):.2f} days of science data collected' in plain and f'{float(manual):.2f} days' in plain
  regime[s]={'science_days_collected':str(collected),'manual_exclude_days_reported':str(manual),'fraction_of_reported_science_days':float(manual/collected),'pointing_excursion_threshold_arcsec':3,'public_document_criterion':'reported pointing-excursion and reaction-wheel frequency-crossing criteria; additional frequency >15Hz condition S106 only; no reconstruction of actual per-cadence mask or logical combination','quality_bit_one_indexed':8}
cd={}
for q in prior['receipts']:
 s=q['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==q['sha256'];rd=csv.DictReader(x for x in b.decode('utf-8-sig').splitlines()if x.strip()and not x.startswith('#'));rd.fieldnames=[v.strip()for v in rd.fieldnames];d={}
 for row in rd:
  t=int(row['ticid']);assert t not in d
  try:v=F(row['rrmscdpp01p0']);assert v>0
  except (ValueError,TypeError,ZeroDivisionError,AssertionError):v=None
  d[t]=v
 cd[s]=d
pairs=[(t,a,b,cd[a][t],cd[b][t])for a in (31,32,33,34)for b in (105,106,107,108,109)for t in sorted(cd[a].keys()&cd[b].keys())]
hosts={t for t,*_ in pairs};assert len(pairs)==14869 and len(hosts)==6406
assert H(''.join(f'{t}\n'for t in sorted(hosts)).encode())==json.loads((P/'PLAN.json').read_bytes())['frozen_roster_sha256']
strata={'all':pairs}
for x in (50,80,120,300,800):strata[str(x)]=[r for r in pairs if r[3]is not None and r[4]is not None and max((F(71,10)*F(r[3]))**2,(F(71,10)*F(r[4]))**2)<=x*x*14]
assert [len(strata[str(x)])for x in (50,80,120,300,800)]==[52,302,1221,6585,10064]
public_counts={}
for s in cd:
 if s not in flags:public_counts[str(s)]={'state':'NO_PUBLISHED_DRN_IN_AVAILABLE_INDEX'};continue
 f=flags[s];public_counts[str(s)]={'published_no_LC':len(f['no']),'published_warning':len(f['warn']),'no_LC_intersection_CDPP':len(f['no']&cd[s].keys()),'warning_intersection_CDPP':len(f['warn']&cd[s].keys()),'warning_categories':{k:len(v)for k,v in f['categories'].items()}}
 assert not f['no']&cd[s].keys(),s
db=sqlite3.connect(':memory:');db.executescript('create table p(n text,t integer,a integer,b integer,primary key(n,t,a,b));create table w(t integer,s integer,primary key(t,s));')
db.executemany('insert into p values (?,?,?,?)',((n,t,a,b)for n,ps in strata.items()for t,a,b,*_ in ps))
db.executemany('insert into w values (?,?)',((t,s)for s,f in flags.items()for t in f['warn']))
out={}
for n,ps in strata.items():
 pv={(t,s)for t,a,b,*_ in ps for s in (a,b)}
 wv={(t,s)for t,s in pv if s in flags and t in flags[s]['warn']}
 pairs_warn=[(t,a,b)for t,a,b,*_ in ps if (t,a)in wv or(t,b)in wv]
 acs=[(t,a,b)for t,a,b,*_ in ps if b in regime];acs_v={(t,s)for t,s in pv if s in regime}
 complete=[(t,a,b)for t,a,b,*_ in ps if a in flags and b in flags]
 assert len(pairs_warn)==db.execute('select count(*) from p where n=? and exists(select 1 from w where w.t=p.t and w.s in (p.a,p.b))',(n,)).fetchone()[0]
 assert len(acs)==db.execute('select count(*) from p where n=? and b in (106,107)',(n,)).fetchone()[0]
 out[n]={'hosts':len({r[0]for r in ps}),'pairs':len(ps),'warned_distinct_visits':len(wv),'warned_hosts':len({t for t,s in wv}),'warned_pairs':len(pairs_warn),'pairs_both_DRN_available':len(complete),'pairs_DRN_unavailable_one_side':len(ps)-len(complete),'ACS_5_11_flagged_regime_distinct_visits':len(acs_v),'ACS_5_11_flagged_regime_hosts':len({t for t,s in acs_v}),'ACS_5_11_flagged_regime_pairs':len(acs)}
print(json.dumps({'scope':json.loads((P/'PLAN.json').read_text())['scope'],'plan_sha256':H((P/'PLAN.json').read_bytes()),'source_tps_audit_sha256':H((T/'RESULT.json').read_bytes()),'sector_target_flags':public_counts,'common_ACS_regime':regime,'public_strata':out,'independent_SQLite_count_parity':True,'protected_access':False,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
