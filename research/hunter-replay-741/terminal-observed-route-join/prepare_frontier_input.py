import hashlib,json,sys,collections as C
from pathlib import Path
p=Path(sys.argv[1]);here=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(here/'RESULT.json').read_bytes();assert H(raw)=='da2af6c3d09c281a2b8869bffa1a956d90cd6b9d9115e588815de0c2e1242d83'
prior=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(prior)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'
rows=json.loads(raw)['rows'];old=json.loads(prior)['rows'];g=C.defaultdict(list)
for r in rows:
 o=old[r['ordinal']]
 for m in o['B_models']:
  k=(r['tic'],r['pass'],r['lane'],o['A_score_lane'],o['B_score_scope'],o['B_fits_sha256'],m['model'])
  v=None if m['status']!='CONDITIONAL_JOINT_FIT_RETURNED' else (o['A_raw_score'],m['signed_z'][0],*m['primary_minus_control_z'])
  a,b=r['A_morphology'],r['B_morphology']
  morph='PASS' if r['both_morphology_pass'] else 'MEASURED_VETO' if 'MEASURED_VETO' in (a,b) else 'UNRESOLVED'
  # For repeat failure, do not assert astrophysical veto; keep it unresolved.
  combined=morph if r['B_repeat'] or morph=='MEASURED_VETO' else 'UNRESOLVED'
  for mode,status in [('MORPH',morph),('REPEAT_MORPH',combined)]:
   g[(k,mode)].append((r['ordinal'],v,status))
def dom(a,b):return all(x>=y for x,y in zip(a,b)) and any(x>y for x,y in zip(a,b))
inp=[];expect=[]
for (k,mode),v in sorted(g.items()):
 key=H(json.dumps(k,separators=(',',':')).encode())
 for i,x,s in v:inp.append('\t'.join([key,mode+':'+s,str(i),'UNESTIMABLE'] if x is None else [key,mode+':'+s,str(i),'FINITE',*map(repr,x)]))
 passv=[(i,x) for i,x,s in v if s=='PASS' and x is not None]
 maximal=sorted(i for i,x in passv if not any(dom(y,x) for j,y in passv))
 rejected=sorted(i for i,x,s in v if s=='MEASURED_VETO')
 unresolved=sorted(i for i,x,s in v if s=='UNRESOLVED' or (s=='PASS' and x is None))
 expect.append((key,mode,*[','.join(map(str,q)) for q in (maximal,rejected,unresolved)]))
(here/'FRONTIER_INPUT.tsv').write_text('\n'.join(inp)+'\n')
(here/'PYTHON_EXPECTED.tsv').write_text('\n'.join('\t'.join(q) for q in sorted(expect))+'\n')
assert len(inp)==594
