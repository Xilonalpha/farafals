"""Research-only fixed public input inversion diagnostic, not astronomical null."""
import ast, hashlib, json, math, sys
from pathlib import Path
import numpy as np
if not __debug__: raise RuntimeError("Assertions required")
here=Path(__file__).resolve().parent
H=lambda b:hashlib.sha256(b).hexdigest()
plan=here/'INVERSION_FEASIBILITY_PLAN.json'
assert H(plan.read_bytes())=='e29a3c827ffb9c186054b6c08a31385abb2163b0b6327621833067b1694592f2'
args=list(map(Path,sys.argv[1:]))
assert len(args)==5, 'Usage: audit_inversion_feasibility.py <custody 15363900> <custody 231717326> <custody 259377017> <prior replay scripts directory> <prior residual replay source>'
sys.path.insert(0,str(args[3].resolve()))
from audit_pairs import fits, flatten, identity
import physical
source_hashes={
    "physical.py":H(Path(physical.__file__).read_bytes()),
    "audit_pairs.py":H((args[3]/"audit_pairs.py").read_bytes()),
    "audit_residual_raw.py":H(args[4].read_bytes())}
assert source_hashes=={"physical.py":"f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c","audit_pairs.py":"4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661","audit_residual_raw.py":"dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d"}
# Extract only the existing exact grouped preprocessor. Never execute the
# prior replay's top-level expensive experiment.
p=args[4]; mod=ast.parse(p.read_bytes())
f=[n for n in mod.body if isinstance(n,ast.FunctionDef) and n.name=='grouped']
assert len(f)==1
group_env={'np':np,'math':math}
exec(compile(ast.Module(body=f,type_ignores=[]),str(p),'exec'),group_env)
grouped=group_env['grouped']
expected=[15363900,231717326,259377017]
results=[]
for root,tic in zip(args[:3],expected,strict=True):
    receipt=root/'terminal-receipt.json';r=json.loads(receipt.read_bytes())
    assert r['tic']==tic
    manifest=json.loads((root/'manifest.json').read_bytes())
    assert manifest['terminalReceiptSha256']==H(receipt.read_bytes())
    rows=[]
    for product in r['verifiedProducts']:
        sector=product['sector'];sha=product['sha256']
        obs,identity_coordinates=fits([str(tic),str(sector),sha,str(root/'fits'/(sha+'.fits'))])
        t,flux,err=obs
        process=grouped if tic==231717326 else lambda o:flatten(o,None)
        orig=process(obs)
        assert len(orig[0])==product['retainedCadences']
        if product['lane']=='FITS_A':
            assert identity(orig) in {x['preparedInputSha256'] for x in manifest['nativeStatusRosters']}
        med=float(np.median(flux)); assert med>0
        # The input transform is an involution up to IEEE arithmetic; no
        # flux clipping, masks, fitting or threshold tuning after inspection.
        invflux=2*med-flux
        inv=process((t,invflux,err))
        _,i,j=np.intersect1d(orig[0],inv[0],return_indices=True)
        assert len(i)>0
        delta=orig[1][i]+inv[1][j]
        # Independent direct algebra using original/inverted relative errors:
        # y_inv = -y * s_inv/s_orig, since b_inv = 2m - b.
        ratio=inv[2][j]/orig[2][i]
        algebra=inv[1][j]+orig[1][i]*ratio
        assert np.max(np.abs(algebra))<1e-10
        weights=ratio**-2
        rows.append(dict(lane=product['lane'],sector=sector,camera=identity_coordinates[1],ccd=identity_coordinates[2],original_sha256=sha,
            native_rows=len(t),prepared_original_rows=len(orig[0]),prepared_inversion_rows=len(inv[0]),intersection=len(i),
            original_only=len(orig[0])-len(i),inversion_only=len(inv[0])-len(i),prepared_original_sha256=identity(orig),prepared_inversion_sha256=identity(inv),
            max_post_detrend_sign_discrepancy_ppm=float(np.max(abs(delta))*1e6),rms_post_detrend_sign_discrepancy_ppm=float(np.sqrt(np.mean(delta**2))*1e6),
            max_relative_inverse_variance_weight_change=float(np.max(abs(weights-1))),max_algebra_residual=float(np.max(abs(algebra))),
            blocks={str(g):int(1+np.count_nonzero(np.diff(orig[0])>g)) for g in (.25,.5)}))
    assert {q['lane'] for q in rows}=={'FITS_A','FITS_B'}
    k25=sum(q['blocks']['0.25'] for q in rows);k50=sum(q['blocks']['0.5'] for q in rows)
    # Exact inclusive rank minimum is at least 1/|G|, provided uniformity
    # on an invariant orbit; this is solely a necessary resolution check.
    ranks=[dict(action=action,sign_blocks=k,optimistic_group_order=2**k,smallest_possible_inclusive_numerator=1,minimum_rank=1/(2**k),
            can_resolve_1_percent_by_group_size=2**k>=100,invariance_demonstrated=False)
           for action,k in [('joint',1),('sector',2),('gap_0.25d',k25),('gap_0.5d',k50)]]
    results.append(dict(tic=tic,receipt_sha256=H(receipt.read_bytes()),products=rows,conditional_rank_resolution=ranks))
out=dict(scope='PUBLIC_DEVELOPMENT_TRANSFORM_DIAGNOSTIC_NOT_NULL_NOT_FAP',plan_sha256=H(plan.read_bytes()),
         preprocessor_source_sha256=source_hashes,
         targets=results,certifiedIndependentNullUnits=0,FAP=None,calibrationEligible=False)
print(json.dumps(out,indent=2,allow_nan=False))
