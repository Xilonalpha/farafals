"""Recompute exact serialized product binding and declared terminal closure
for the new actual public worker receipts, reusing the prior independent parser."""
import ast,hashlib,json,pathlib,zipfile
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
src=(R/'terminal-history-binding/verify.py').read_bytes()
tree=ast.parse(src);names={'sha','skip','members','array','binding','closure'}
nodes=[n for n in tree.body if isinstance(n,ast.FunctionDef)and n.name in names or isinstance(n,ast.Assign)and any(isinstance(t,ast.Name)and t.id in {'D','UNRESOLVED','INCOMPLETE','UNAVAILABLE'}for t in n.targets)]
assert len(nodes)==10;exec(compile(ast.Module(body=nodes,type_ignores=[]),'prior_independent_parser','exec'),globals())
p=P/'new-52810766364.zip';raw=p.read_bytes();assert H(raw)=='2b28d78426baeb05020261c56c38c67fcec54f0e7318a282e8c5cc728bb8e76d'
out=[]
with zipfile.ZipFile(p)as z:
 for name in sorted(z.namelist()):
  if not name.endswith('terminal-receipt.json'):continue
  b=z.read(name);s=b.decode();r=json.loads(s);e=r['terminalFamilyEndpoint'];v,unesc,nprod=binding(s,r);status,reasons,u=closure(r,e)
  assert v==e['selectedProductBindingSha256'] and status==e['status'] and reasons==e['reasons'] and u==e['unresolvedLanes']
  assert e['completeFamilyMaximum'] is None and not e['calibrationEligible']
  out.append(dict(receipt_sha256=H(b),products=nprod,archived_product_binding_exact=True,plain_serializer_equal=unesc==v,terminal_status=status,all_reasons_match=True,unresolved_lanes_match=True,unresolved_lanes=len(u),reason_count=len(reasons)))
assert len(out)==2
print(json.dumps(dict(scope='ACTUAL_NEW_WORKER_TERMINAL_CLOSURE_NOT_CALIBRATION',prior_parser_sha256=H(src),records=out,FAP=None,FPP=None,NFPP=None,protected_access=False),sort_keys=True,indent=2))
