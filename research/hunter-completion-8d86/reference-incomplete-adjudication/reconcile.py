"""Reconcile archived individual negative-PDCSAP and replay failure receipts.
Retrospective custody verification, not new experimentation or null certification."""
from pathlib import Path
import collections as C,csv,hashlib,io,json,re,sys,zipfile
H=lambda b:hashlib.sha256(b).hexdigest()
archive=Path(sys.argv[1]);geo=Path(sys.argv[2])
assert H(archive.read_bytes())=='5571f0b36ef32f6bd3fd0985ce60b455fd477e461dbed7a2f8732e609e188f9a'
assert H(geo.read_bytes())=='c4769408ba2f2e2d6cc6752be78b5f7471221d688b67ddfe23bf225aa6b43f2a'
g={};bad={}
for l in geo.open():
 r=json.loads(l)['acquisition'];k=(str(r['tic']),r['side']);assert k not in g;g[k]=r
 if r['status']!='TRANSFERRED_VERIFIED':bad[k]=r
assert len(g)==20000 and len(bad)==27
with zipfile.ZipFile(archive) as z:
 m={}
 for line in z.read('SHA256SUMS.txt').decode().splitlines():
  h,n=line.split(maxsplit=1);n=n.lstrip('*').removeprefix('./');assert n not in m;m[n]=h
 def read(n):
  b=z.read(n);assert H(b)==m[n];return b
 queue=json.loads(read('processing/REFERENCE-QUEUE.json'));assert len(queue)==10000 and all(r['role']=='REFERENCE' for r in queue)
 targets={str(r['tic']) for r in queue};assert len(targets)==10000
 incomplete=C.defaultdict(list);med=[];sap=[];verified=set();types=C.Counter()
 for n in sorted(m):
  if not re.fullmatch(r'processing/UNUSABLE-FITS-\d+(?:-[AB])?\.json',n):continue
  x=json.loads(read(n))
  if 'receipt' in x:
   r=x['receipt'];key=(str(r['tic']),r['side']);assert r==bad[key] and x['status']=='INTEGRITY_OK_UNUSABLE_FOR_FROZEN_PDCSAP_NORMALIZATION_NOT_NULL'
   sha={a['sha256'] for a in r['attempts']};assert len(sha)==1 and len(r['attempts'])==2 and all(a['exit']==0 and 'NONPOSITIVE_PDCSAP_MEDIAN' in a['verification_error'] for a in r['attempts'])
   assert set(x['checksum'])=={'PRIMARY','LIGHTCURVE','APERTURE'} and x['median_pdcsap']<=0
   med.append(x['median_pdcsap']);sap.append(x['median_SAP']);types['original_explicit_nonpositive_median']+=1
  else:
   key=(str(x['tic']),x['side']);r=bad[key];assert x['status']=='INTEGRITY_VERIFIED_BUT_STANDARD_PREFLIGHT_NORMALIZATION_UNUSABLE'
   assert x['archive_and_mast_byte_identical'] and x['complete_EOF'] and x['median_PDCSAP_FLUX']<=0 and not x['scientific_null'] and not x['kotlin_replay_attempted']
   assert all(a['sha256']==x['sha256'] and a['bytes']==x['bytes'] and a['exit']==0 for a in r['attempts'])
   med.append(x['median_PDCSAP_FLUX']);types['generic_initial_assertion_later_nonpositive_median']+=1
  assert key not in verified and key[0] in targets;verified.add(key);incomplete[key[0]].append(key[1])
 assert verified==bad.keys() and len(incomplete)==21 and sum(len(v)==2 for v in incomplete.values())==6
 scoped=set();admitted=set()
 for n in sorted(m):
  if not re.fullmatch(r'processing/replay-\d{4}-\d+/A-frozen.tsv',n):continue
  stem=n.rsplit('/',1)[0];ar=read(n);br=read(stem+'/B-fixed.tsv');pr=read(stem+'/PRODUCTS.tsv')
  tab=lambda b:list(csv.DictReader(io.StringIO(b.decode()),delimiter='\t'))
  A={r['tic'] for r in tab(ar)};B={r['tic'] for r in tab(br)};P=tab(pr);pt={r['tic'] for r in P}
  assert A==B and A<=pt and not (pt&admitted);admitted.update(pt);scoped.update(A)
 assert len(scoped)==9978 and len(admitted)==9979 and not scoped&incomplete.keys()
 missing=admitted-scoped;assert len(missing)==1 and not missing&incomplete.keys()
 # Exact already archived retry only, not a new run.
 t=next(iter(missing));stem=f'processing/RETRY-{t}'
 a=json.loads(read(stem+'/AUDIT.json'));dA=json.loads(read(stem+'/DETREND-A.json'));dB=json.loads(read(stem+'/DETREND-B.json'))
 assert str(a['tic'])==str(dA['tic'])==str(dB['tic'])==t
 assert a['verdict']=='FROZEN_DETREND_QUALITY_GUARD_B_LT200_NO_NUMERIC_ENDPOINT_NOT_NULL'
 assert a['isolated_root_cause']['A']['detrended_count']==dA['detrended_count']==613
 assert a['isolated_root_cause']['B']['detrended_count']==dB['detrended_count']==191
 assert dA['measured_count']==12150 and dB['measured_count']==12485
 assert dB['verdict']=='FROZEN_LOAD_GUARD_DETRENDING_RETAINED_LT_200'
 assert dA['verdict']=='GUARD_NOT_REPRODUCED'
 assert dA['sha256_fits']==g[t,'A']['sha256'] and dB['sha256_fits']==g[t,'B']['sha256']
 assert targets-scoped==set(incomplete)|missing
 out={'scope':'RETROSPECTIVE_REFERENCE_INCOMPLETE_CUSTODY_ADJUDICATION_NOT_NULL','roster':len(targets),'scoped':len(scoped),'incomplete':len(targets-scoped),'all_incomplete_accounted_for':True,'native_unusable_products':len(verified),'native_unusable_hosts':len(incomplete),'one_product_hosts':sum(len(v)==1 for v in incomplete.values()),'both_product_hosts':sum(len(v)==2 for v in incomplete.values()),'source_receipt_types':dict(types),'nonpositive_PDCSAP_medians':len(med),'PDCSAP_median_range':[min(med),max(med)],'SAP_medians_available':len(sap),'SAP_positive_medians':sum(v>0 for v in sap),'remaining_admitted_pair_replay_guard':{'pairs':len(missing),'A_measured':dA['measured_count'],'A_detrended':dA['detrended_count'],'B_measured':dB['measured_count'],'B_detrended':dB['detrended_count'],'required_minimum':200,'verdict':a['verdict']},'eligible_nulls_from_incomplete':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
 print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
