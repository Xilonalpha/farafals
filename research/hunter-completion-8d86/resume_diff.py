"""Only resource counters, progress events and derived transition hashes may differ."""
from pathlib import Path
import sys,json,hashlib
if not __debug__:raise RuntimeError('Assertions required')
def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()
def compare(base,tic):
    left=base/str(tic)
    right=base/(str(tic)+'-single')
    def data(f):return json.loads(f.read_bytes())
    def ledger(dir):
        return {str(p.relative_to(dir)):digest(p) for p in dir.rglob('*') if p.is_file()}
    l,r=map(ledger,(left,right))
    assert set(l)==set(r) and len(l)>25
    assert {k for k in l if l[k]!=r[k]}=={'yield.json','decision.json'}
    assert data(left/'yield.json')['status']=='YIELDED' and r['decision.json']==r['yield.json']
    a,b=[data(d/'decision.json') for d in [left,right]]
    assert a['tic']==b['tic']==tic and a['status']==b['status']=='A_BELOW_THRESHOLD'
    assert a.keys()==b.keys()
    assert {k for k in a if a[k]!=b[k]}<={'grids','trace','phases'}
    work={'spentWork','attemptWorkSpent','workChunkRenewals'}
    def diff(x,y):
        assert x.keys()==y.keys()
        return {k for k in x if x[k]!=y[k]}
    changed=set()
    for x,y in zip(a['grids'],b['grids'],strict=True):
        changed.update(diff(x,y))
    assert changed<=work
    assert diff(a['trace'],b['trace'])<={'lanes','transitions'}
    lanes=set()
    for x,y in zip(a['trace']['lanes'],b['trace']['lanes'],strict=True):
        if x!=y:
            assert diff(x,y)=={'detail'} and x['status']=='GRID_RETURNED_COMPLETE'
            assert diff(x['detail'],y['detail'])<=work
            lanes.add((x['pass'],x['lane']))
    for x,y in zip(a['trace']['transitions'],b['trace']['transitions'],strict=True):
        if x!=y:
            assert diff(x,y)=={'detailSha256'} and x['status']=='GRID_RETURNED_COMPLETE'
            assert (x['pass'],x['lane']) in lanes
    common=''.join(l[k]+'  '+k+'\n' for k in sorted(l) if l[k]==r[k])
    return dict(tic=tic,identical_files=len(l)-2,custody_sha256=hashlib.sha256(common.encode()).hexdigest(),
                counters=sorted(changed),different_lane_counters=len(lanes),
                progress_events=[len(a['phases']),len(b['phases'])],resumed=l['decision.json'],reference=r['decision.json'])
if __name__=='__main__':
    rows=[compare(Path(sys.argv[1])/'android',t) for t in (167549764,260371854,279090383,350843855)]
    print(json.dumps(dict(experiment='HOST_RESTART_OF_RUNNER_NOT_OS_PROCESS',rows=rows,
                          byte_identical_files=sum(r['identical_files'] for r in rows)),indent=2))
