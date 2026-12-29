import json,csv,collections,pathlib,hashlib,gzip,re,io,decimal
p=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(p/'CATALOG_HOST_FRAME_PLAN.json').read_bytes();plan=json.loads(raw);q=p.parent/'public-precision-frame'
def read(f,expected):
 b=f.read_bytes();assert H(b)==expected;return list(csv.DictReader(io.StringIO(b.decode('utf-8-sig'))))
ctoi=read(p/'ctois.csv',plan['ctoi_sha256']);toi=read(p/'tois.csv',plan['toi_sha256']);ps=read(q/'catalogue-raw/pscomppars-rows.csv',plan['pscomppars_sha256']);assert len(ctoi)==5139 and len(toi)==8198 and len(ps)==6488
ci={r['CTOI']:r for r in ctoi};ti={r['TOI']:r for r in toi};assert len(ci)==len(ctoi) and len(ti)==len(toi)
def tic(r):
 t=r['TIC ID'].strip();assert re.fullmatch(r'\d+',t) and int(t)>0;return int(t)
def label(s):
 # normalize decimal label without any float conversion
 return decimal.Decimal(s.strip().removeprefix('TIC ')).normalize()
by_toi={label(x):r for x,r in ti.items()};alias=0;bad=0;promoted_hosts=set()
for r in ctoi:
 x=r['Promoted to TOI'].strip()
 if x:
  t=by_toi.get(label(x));
  if t is not None and tic(t)==tic(r) and t['Previous CTOI'].strip() and label(t['Previous CTOI'])==label(r['CTOI']):alias+=1;promoted_hosts.add(tic(r))
  else:bad+=1
assert alias==830 and bad==0
candidate_c=[r for r in ctoi if r['Discovery'].strip().upper()=='TESS' and not r['Promoted to TOI'].strip() and (r['TFOPWG Disposition'].strip() in ('PC','APC') or (not r['TFOPWG Disposition'].strip() and r['User Disposition'].strip()=='PC'))]
candidate_t=[r for r in toi if r['TFOPWG Disposition'].strip() in ('PC','APC')]
c={tic(r) for r in candidate_c};t={tic(r) for r in candidate_t};known_c={tic(r) for r in ctoi if r['TFOPWG Disposition'].strip() in ('CP','KP')};known_t={tic(r) for r in toi if r['TFOPWG Disposition'].strip() in ('CP','KP')};confirmed=set()
for r in ps:
 x=r['tic_id'].strip()
 if x:
  m=re.fullmatch(r'TIC\s+(\d+)',x,re.I);assert m;confirmed.add(int(m[1]))
known=known_c|known_t|confirmed;allc=c|t;unconfirmed=allc-known
fp={tic(r) for r in ctoi if r['TFOPWG Disposition'].strip() in ('FP','FA') or r['User Disposition'].strip()=='FP'}|{tic(r) for r in toi if r['TFOPWG Disposition'].strip() in ('FP','FA')}
# public product index only, no protected roster read. Keep counts only, never candidate IDs in output.
b=(q/'NATIVE_FRAME_ACQUISITION.json').read_bytes();assert H(b)==plan['native_receipt_sha256'];a=json.loads(b);assert a['verified']==100 and a['deferred']==0
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');sectors=collections.defaultdict(set);n=0;native_duplicates=0
for x in a['all_receipts']:
 b=(q/'native-index-raw'/x['name']).read_bytes();assert H(b)==x['sha256'] and len(b)==x['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==x['expected_git_sha']
 for l in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(l);assert m;s0,t0=map(int,m.groups());n+=1
  if t0 in allc:
   if s0 in sectors[t0]:native_duplicates+=1
   sectors[t0].add(s0)
assert n==1644081 and native_duplicates==0

def summ(ids):
 hist=collections.Counter(len(sectors[t0]) for t0 in ids)
 return {'hosts':len(ids),'native_0_sectors':hist[0],'native_1_sector':hist[1],'native_ge_2_sectors':sum(v for k,v in hist.items() if k>=2),'native_ge_3_sectors':sum(v for k,v in hist.items() if k>=3),'native_both_halves':sum(any(s<=54 for s in sectors[t0]) and any(s>=55 for s in sectors[t0]) for t0 in ids),'other_documented_FP_or_FA_host':len(ids&fp),'max_native_sectors':max(hist,default=0)}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'public_ctoi_rows':len(ctoi),'public_toi_rows':len(toi),'reciprocal_ctoi_promoted_to_toi_aliases':alias,'alias_conflicts':bad,'unconfirmed_ctoi_candidate_rows':len(candidate_c),'unconfirmed_toi_candidate_rows':len(candidate_t),'candidate_ctoi_hosts':len(c),'candidate_toi_hosts':len(t),'hosts_in_both_candidate_lists':len(c&t),'union_candidate_hosts':len(allc),'known_confirmed_host_exclusions':len(allc&known),'strata':{'ctoi_only_without_known_confirmed':summ((c-t)-known),'toi_only_without_known_confirmed':summ((t-c)-known),'both_without_known_confirmed':summ((t&c)-known),'union_without_known_confirmed':summ(unconfirmed)},'protected_population_access':False,'photometry_downloads':0,'individual_identity_requests':0,'BJD_time_scale':'UNKNOWN_NOT_FOR_MASKING','scientific_candidates_validated':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
