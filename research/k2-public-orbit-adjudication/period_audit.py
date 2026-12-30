import ast,collections,csv,hashlib,io,json,re,sys,zipfile,pathlib
from fractions import Fraction as F
p=pathlib.Path(__file__).resolve().parent
H=lambda b:hashlib.sha256(b).hexdigest()
pp=json.loads((p/'PERIOD_PLAN.json').read_bytes())
assert H((p/'RESULT.json').read_bytes())==pp['join_result_sha256']
# Reuse the authenticated reference-only audit without exporting private joins.
import contextlib,runpy
with contextlib.redirect_stdout(io.StringIO()) as buff:
 ns=runpy.run_path(str(p/'audit.py'),run_name='__main__')
assert json.loads(buff.getvalue())==json.loads((p/'RESULT.json').read_bytes())
assert len(ns['matched_direct'])==3 and all(len(items)==1 for items in ns['matched_direct'].values())
matched={t:items[0]for t,items in ns['matched_direct'].items()}
assert all(x['pl_tsystemref']=='BJD' for x in matched.values())
ar=pathlib.Path(sys.argv[2]);pa=pathlib.Path(sys.argv[3])
assert H(ar.read_bytes())==pp['prior_reference_checkpoint_sha256'] and H(pa.read_bytes())==pp['prior_reference_audit_sha256']
with zipfile.ZipFile(pa) as z:
 idx={n:h for h,n in (ln.split('  ',1)for ln in z.read('REFERENCE-INPUTS.sha256').decode().splitlines())}
with zipfile.ZipFile(ar) as z:
 def read(n):
  assert n in idx;v=z.read(n);assert H(v)==idx[n];return v
 queue=json.loads(read('processing/REFERENCE-QUEUE.json'));assert len(queue)==10000 and all(r['role']=='REFERENCE'for r in queue) and set(int(r['tic'])for r in queue)==set(ns['refs'])
 dirs=sorted(n.rsplit('/',1)[0]for n in idx if re.fullmatch(r'processing/replay-\d+-\d+/A-frozen.tsv',n));assert len(dirs)==836
 A={};B={};total=0
 for d in dirs:
  av=read(d+'/A-frozen.tsv');bv=read(d+'/B-fixed.tsv');assert H(av)==read(d+'/A-SEAL.sha256').decode().split()[0]
  aa=list(csv.DictReader(io.StringIO(av.decode()),delimiter='\t'));bb=list(csv.DictReader(io.StringIO(bv.decode()),delimiter='\t'))
  ai={int(r['tic'])for r in aa};bi={int(r['tic'])for r in bb};assert ai==bi and ai<=set(ns['refs']) and len(ai)==len(aa)==len(bb);total+=len(ai)
  for r in aa:
   t=int(r['tic'])
   if t in matched:assert t not in A;A[t]=r
  for r in bb:
   t=int(r['tic'])
   if t in matched:assert t not in B;B[t]=r
assert total==9978 and set(A)==set(B)
def classify(x,p):
 try:v=F(x)
 except (ValueError,ZeroDivisionError):return 'UNAVAILABLE'
 if v<=0:return 'UNAVAILABLE'
 for f,n in [(F(1),'DIRECT'),(F(1,3),'THIRD'),(F(1,2),'HALF'),(F(2),'DOUBLE'),(F(3),'TRIPLE')]:
  if abs(v/(f*p)-1)<=F(1,100):return n
 return 'OTHER'
c=collections.Counter()
for t,d in matched.items():
 if t not in A:c['archive_replay_missing']+=1;continue
 x,y=A[t],B[t];cp=F(d['pl_orbper']);c['scoped_replay_present']+=1
 c['catalog_period_inside_A_grid']+=F(x['gridMin'])<=cp<=F(x['gridMax'])
 c['catalog_period_below_A_grid']+=cp<F(x['gridMin'])
 c['catalog_period_above_A_grid']+=cp>F(x['gridMax'])
 for label,v in [('A_diagnostic',x['diagP']),('A_fit',x['fitP']),('B_blind_diagnostic',y['BblindDiagP']),('B_blind_fit',y['BblindP'])]:
  c[label+'_'+classify(v,cp)]+=1
 for name,value in [('Aqualifies',x['qualifiesA']),('A_veto',x['vetoA']),('Bfixed',y['BfixedStatus']),('Brepeat',y['Brepeat']),('firstFailure',y['firstFailure'])]:c[name+'_'+value]+=1
out={'scope':pp['scope'],'candidate_events':len(matched),'reference_replay_dirs':len(dirs),'reference_replay_rows':total,'catalogue_time_standard_ambiguous':len(matched),'epoch_comparison_performed':False,'counts':dict(c),'null_certified':0,'protected_access':False,'new_photometry':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))
