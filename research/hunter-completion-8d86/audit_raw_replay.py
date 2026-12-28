"""Independent numerical check against original FITS and retained runner evidence; not calibrated."""
from pathlib import Path
import hashlib, json, struct, math, sys
import numpy as np
from audit_pairs import fits, flatten, identity, prepared, solve, kernel, H, reference
if not __debug__: raise RuntimeError("Assertions required")
root=Path(sys.argv[1]); record=json.loads((root/'terminal-receipt.json').read_text()); assert record['tic'] in (15363900,259377017)
series={}
for p in record['verifiedProducts']:
    x,block=fits([str(record['tic']),str(p['sector']),p['sha256'],str(root/'fits'/(p['sha256']+'.fits'))]); a=flatten(x,None)
    assert len(a[0])==p['retainedCadences']; series[p['lane']]=a
assert set(series)=={'FITS_A','FITS_B'}
a=series['FITS_A']; fold=kernel(Path(__file__).with_name('public_fold.so')); checks=[]
for g in record['completedGrids']:
    n=g['requestedGridPoints']; lo,hi=g['minimumDays'],g['maximumDays']; step=(math.log(hi)-math.log(lo))/(n-1)
    periods=np.array([hi*math.exp(-j*step) for j in range(n)]); periods[-1]=lo
    q=g['orderedScoreReadback']['rawArchive']['identitySha256']; s=g['windowCountCheckpointEvidence']['rawStatusArchive']['identitySha256']
    p=np.fromfile(root/'ordered-grid-v1'/q[:2]/(q+'.bin'),dtype='>f8',offset=108)
    c=np.fromfile(root/'ordered-window-counts-v1'/s[:2]/(s+'.bin'),dtype='>i4',offset=104).reshape(n,3)
    score,count=solve(fold,a,g['phaseBins'],periods)
    assert np.array_equal(count,c[:,0]) and not c[:,1:].any(), (g['band'],np.sum(count!=c[:,0]))
    delta=float(np.max(abs(score-p))); assert np.allclose(score,p,rtol=1e-10,atol=1e-18),(g['band'],delta)
    sde=float((score.max()-score.mean())/score.std()); d=abs(sde-g['uncensoredBlsSde']); assert d<1e-9
    assert int(score.argmax())==int(p.argmax())==g['orderedScoreReadback']['firstMaximumOrdinal']
    checks.append(dict(band=g['band'],periods=n,finite=int(count.sum()),maximum_abs_difference=delta,sde_abs_difference=d,first_maximum_ordinal=int(score.argmax())))
    print(g['band'],n,int(count.sum()),delta,d,flush=True,file=sys.stderr)
native=[]
for path in sorted(root.glob('native-rank-status-v2/*/*.json')):
    r=json.loads(path.read_text()); assert r['preparedInputSha256']==identity(a)
    decode=lambda s:struct.unpack('>d',struct.pack('>q',int(s)))[0]
    p=decode(r['trialPeriodBits']); expected=[decode(w) for w in r['originalRawWords']]
    actual,c=reference(prepared(a),p,False)
    assert np.array_equal(actual,expected),(r['rank'],actual,expected)
    native.append(dict(rank=r['rank'],period_days=p,word_count=len(actual),exact_words=True))
assert sorted(r['rank'] for r in native)==list(range(1,13))
report=dict(scope='INDEPENDENT_ORIGINAL_PUBLIC_FITS_NUMERICAL_REPLAY_NOT_NULL_OR_FAP',input_cadences={k:len(v[0]) for k,v in series.items()},prepared_A=identity(a),grids=checks,native=native,periods=sum(x['periods'] for x in checks),finite_windows=sum(x['finite'] for x in checks),terminalFamilyMaximum=None,FAP=None,calibrationEligible=False)
print(json.dumps(report,indent=2,allow_nan=False))

