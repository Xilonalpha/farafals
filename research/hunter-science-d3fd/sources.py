"""Join the pre-existing 25 PRF sources to their pinned public TIC originals."""
import ast,csv,hashlib,json,math
from pathlib import Path
if not __debug__: raise RuntimeError('Assertions required')
def blob(path):
    b=path.read_bytes()
    return hashlib.sha1(b'blob '+str(len(b)).encode()+b'\0'+b).hexdigest()
def sources():
    base=Path('repair_audit/planet_hunter/hunter-sensitivity-20261222/fpp-stability')
    code=Path('research/prf-tail-astrometry-result-20261225/reproduce.py').read_text()
    expr=next(n for n in ast.parse(code).body if isinstance(n,ast.Assign) and getattr(n.targets[0],'id',None)=='inputs')
    dataset=json.loads(ast.literal_eval(expr.value.args[0]))
    result=[]
    for group in dataset:
        paths=[base/('tic-'+s+'.ecsv') for s in ('103633434','21744120','366517337')]
        e,=[p for p in paths if blob(p)==group['ticBlob']]
        star=base/e.stem.split('-')[1]/'stars.csv'
        assert blob(star)==group['starsBlob']
        tic=list(csv.DictReader((l for l in e.read_text().splitlines() if not l.startswith('#')),delimiter=' '))
        rows=list(csv.DictReader(star.read_text().splitlines()))
        for s in group['arr']:
            def match(q):return abs(float(q['ra'])-s['ra'])<1e-10 and abs(float(q['dec'])-s['dec'])<1e-10
            a,=[q for q in tic if match(q)]
            b,=[q for q in rows if match(q)]
            assert a['GAIA'].isdigit() and a['ID']==b['ID']
            assert a['version']==s['version'] and a['PMflag']==s['pmFlag']
            assert float(a['Tmag'])==float(b['Tmag'])
            for k in ('RA_orig','Dec_orig','e_RA_orig','e_Dec_orig','pmRA','pmDEC','e_pmRA','e_pmDEC'):
                assert math.isclose(float(a[k]),s[k],rel_tol=1e-12)
            result.append(dict(sec=group['sec'],star=s,gaia=a['GAIA'],tic=a['ID'],tmag=float(a['Tmag']),
                error=float(a['e_Tmag']) if a['e_Tmag'] else None,parallax=float(a['plx']) if a['plx'] else None,
                parallax_error=float(a['e_plx']) if a['e_plx'] else None,photometry=a['TESSflag']))
    assert len(result)==len(set(x['gaia'] for x in result))==25
    return result
if __name__=='__main__':print(json.dumps([x['gaia'] for x in sources()]))
