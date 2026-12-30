"""Actual terminal branch rank comparisons; use only the pinned public receipt ZIP."""
import collections,hashlib,itertools,json,math,pathlib,sqlite3,statistics,struct,zipfile
P=pathlib.Path(__file__).parent; H=lambda b:hashlib.sha256(b).hexdigest(); plan=json.loads((P/'PLAN.json').read_bytes()); archive=P/'public-terminal-worker-52810766364.zip'; assert H(archive.read_bytes())==plan['artifact']['sha256']
def bits(x):return struct.unpack('>Q',struct.pack('>d',x))[0]
def summary(x):return {'n':len(x),'min':min(x),'median':statistics.median(x),'max':max(x)} if x else {'n':0}
def extract(rows,lane):
 out={}
 for r in rows:
  d=r['discoveryScore']; seal=r['aSealPayload']; assert H(seal.encode())==r['aSealSha256']; s=json.loads(seal); assert s['row']==d and s['rank']==r['rank'] and s['identity']==r['rankJournalIdentitySha256']
  assert d['usesHoldoutFlux'] is False and d['lane']==lane and int(s['periodBits'])==bits(r['trialPeriodDays'])
  b=bits(r['trialPeriodDays']); assert b not in out
  f=d['rawScore']; assert f is not None and math.isfinite(f) and int(d['rawScoreBits'])==bits(f)
  assert d['scoreStatus']=='FINITE_UNCENSORED_SCORE' and d['boxStatus']=='ESTIMABLE_A_BOX'
  out[b]=r
 return out
out=[]
with zipfile.ZipFile(archive)as z, sqlite3.connect(':memory:')as db:
 for p in (n for n in z.namelist() if n.endswith('terminal-receipt.json')):
  tr=json.loads(z.read(p)); assert tr['receiptWriterBuild']['source_exact_git_commit']==plan['artifact']['source_commit']
  f=p.split('/')[1]; reviews=[]
  for n in z.namelist():
   if n.startswith(f'terminal-output/{f}/custody/reviews/')and n.endswith('.json'):
    b=z.read(n); assert H(b)==pathlib.Path(n).stem
    r=json.loads(b)
    if r.get('searchTermination') in ('A_BELOW_THRESHOLD','B_CONTROL_ALERT') and 'astropyBls' in r['diagnostic']:reviews.append(r)
  assert len(reviews)==1
  d=reviews[0]['diagnostic']; a=extract(d['astropyBls']['trialOutcomes'],'ASTROPY_FIXED_LOGLIKELIHOOD_V1'); k=extract(d['alternateRankOutcomes'],'KOTLIN_FIXED_SIGNAL_RESIDUE_V1')
  # SQLite uses exact decimal TEXT for unsigned ieee words, not floating approximate matches.
  db.executescript('drop table if exists a;drop table if exists k;create table a(b text primary key);create table k(b text primary key)')
  db.executemany('insert into a values (?)',[(str(x),)for x in a]);db.executemany('insert into k values (?)',[(str(x),)for x in k]); inter=set(a)&set(k); assert db.execute('select count(*) from a join k using(b)').fetchone()[0]==len(inter)
  ga=[r['discoveryScore']['geometry'] for r in a.values()]; vals=[(g['logLikelihood'],g['conditionalSnr']**2/2) for g in ga]
  assert all(v>0 and w>0 for v,w in vals)
  rat=[v/w for v,w in vals]; err=[abs(g['conditionalSnr']-g['relativeDepth']/g['conditionalDepthError']) for g in ga]
  inversions=sum((v1-v2)*(w1-w2)<0 for (v1,w1),(v2,w2) in itertools.combinations(vals,2))
  pairs=[]
  for b in sorted(inter):
   u=a[b]['discoveryScore']['geometry']; v=k[b]['discoveryScore']['geometry']; per=u['periodDays']; shift=(u['epochBtjd']-v['epochBtjd']+per/2)%per-per/2
   pairs.append((abs(shift)*1440,abs(u['durationHours']-v['durationHours'])*60,abs(u['relativeDepth']*1e6-v['depthPpm'])))
  out.append({'fixture_scope':tr['campaign'],'terminal_decision':tr['workerScientificDecision'],'native_rank_count':len(a),'alternate_rank_count':len(k),'exact_period_common_count':len(inter),'rank_union_count':len(set(a)|set(k)),'exact_period_SQLite_parity':True,'native_likelihood_div_half_z_squared':summary(rat),'native_SNR_vs_depth_over_error_max_abs':max(err),'native_likelihood_vs_z_squared_order_inversions':inversions,'native_rank_pairs':len(list(itertools.combinations(vals,2))),'native_holdout_status_counts':dict(collections.Counter(r['box']['fixedBStatus'] for r in a.values())),'alternate_holdout_status_counts':dict(collections.Counter(r['box']['holdoutStatus'] for r in k.values())),'overlap_epoch_circular_difference_minutes':summary([p[0]for p in pairs]),'overlap_duration_difference_minutes':summary([p[1]for p in pairs]),'overlap_depth_difference_ppm':summary([p[2]for p in pairs]),'terminal_family_maximum':tr['terminalFamilyEndpoint']['completeFamilyMaximum'],'terminal_calibration_eligible':tr['terminalFamilyEndpoint']['calibrationEligible']})
assert len(out)==2
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'source_artifact_sha256':plan['artifact']['sha256'],'records':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':False},indent=2,sort_keys=True))
