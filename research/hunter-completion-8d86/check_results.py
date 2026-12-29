"""Consistency, decision boundaries and damage rejection. No validation population input."""
from pathlib import Path
import math,json,sys,tempfile,shutil
import numpy as np
from control_screen import admitted,graph,run as screen
from motion import run as propagate
from resume_diff import compare
from strata import tests
from audit_pairs import here,read,H,raw
if not __debug__:raise RuntimeError('Assertions required')
def verify(out):
    gate=screen()
    assert json.loads(json.dumps(gate))==read(here/'CONTROL.json')
    assert gate['independent_qualified']==0 and not gate['release_authorized']
    assert len(gate['ccd_components'])==4 and len(gate['camera_components'])==2
    assert graph('abc',[('a','c'),('b','c')])==[('a','b','c')]
    sample={key:True for key in gate['cases'][0]['evidence']}
    assert admitted(**sample)
    for k in sample:
        for fail in (1,False,None,'True'):
            assert not admitted(**{**sample,k:fail})
    assert tests() is not None
    r=read(here/'DEB-RESULT.json')
    assert r['fpp'] is None and not r['selected']
    for mode in ['legacy','unobserved']:
        subset=[x for x in r['records'] if x['mode']==mode]
        assert [x['rep'] for x in subset]==list(range(4))
        for x in subset:
            assert x['rows']==32384 and x['complete'] and x['finite']<=x['rows']
            assert x['half_stable']==(abs(x['logz']-x['first_half'])<=math.log(1.25))
        logs=np.array([x['logz'] for x in subset])
        w=np.exp(logs-max(logs))
        assert np.isclose(np.ptp(logs),r['summary'][mode]['spread'])
        assert np.isclose(w.std(ddof=1)/2/w.mean(),r['summary'][mode]['replicate_mcse'])
    assert sum(x['half_stable'] for x in r['records'])==1
    res=propagate()
    ref=read(here/'MOTION.json')
    assert res['physical_exclusions']==0 and res['unresolved']==22 and res['nfpp'] is None
    for cat in ['rows','positions','summary']:
        for a,b in zip(res[cat],ref[cat],strict=True):
            assert set(a)==set(b)
            for k,v in a.items():
                if isinstance(v,(float,list)):assert np.allclose(v,b[k],atol=1e-10,rtol=1e-10)
                else:assert v==b[k]
    pairs=read(here/'PAIRS.json')
    assert len(pairs['cases'])==54
    for x in pairs['cases']:assert x['sha256']==H(raw(out/'pairs'/(x['id']+'.json')))
    base=out/'android'
    for x in read(here/'RESUME.json')['rows']:
        assert compare(base,x['tic'])==x
    # Damage a *temporary copy*. Reject one changed rank and one removed spectrum.
    with tempfile.TemporaryDirectory() as work:
        root=Path(work)
        for name in ['167549764','167549764-single']:shutil.copytree(base/name,root/name)
        assert compare(root,167549764)
        for pattern in ['**/0-research-a.json','**/*.scores']:
            p=next((root/'167549764').glob(pattern))
            saved=p.read_bytes()
            if pattern.endswith('.scores'):p.unlink()
            else:p.write_bytes(saved[:-1]+bytes([saved[-1]^1]))
            try:compare(root,167549764)
            except AssertionError:pass
            else:raise AssertionError('damaged restart data admitted')
            p.write_bytes(saved)
    print('PASS public replay and reference integrity, strata, control screen, PRF, damage tests')
    print('INELIGIBLE for protected validation')
if __name__=='__main__':verify(Path(sys.argv[1]))
