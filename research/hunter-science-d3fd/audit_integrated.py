"""Crash after the residual JNI seal. Independently validate both passes for both executions."""
import json,re,sys,math
from pathlib import Path
from catalog_audit import audit,H,raw,read,root
if not __debug__:raise RuntimeError('Assertions required')
def diff(x,y):
    assert x.keys()==y.keys()
    return {k for k in x if x[k]!=y[k]}
def ledger(m):return {str(p.relative_to(m)):H(raw(p)) for p in m.rglob('*') if p.is_file()}
def run(work,base):
    b=base/'integrated'
    t='388104525'
    logs={}
    for mode in ('stop','resume','continuous'):
        f=b/(t+'-'+mode+'.log')
        log=f.read_text()
        assert 'CLOCK_TEST_OK_CHANGED_AND_TRUNCATED_REJECTED' in log
        pid=int(re.search(r'pid=(\d+)',log)[1])
        if mode=='stop':
            assert 'HALT_AFTER_JNI_A files=4' in log
            marker=(b/(t+'.sealed')).read_text().splitlines()
            assert len(marker)==5 and int(marker[0])==pid
            for line in marker[1:]:
                path,digest,mtime=line.split()
                assert not Path(path).is_absolute() and '..' not in Path(path).parts
                p=b/t/path
                assert H(raw(p))==digest and p.stat().st_mtime_ns//1000000==int(mtime)
        else:
            assert 'WORKMANAGER=SUCCEEDED' in log and 'OK (1 test)' in log and 'Exception' not in log
            assert 'TPF_REQUESTS='+('0' if mode=='resume' else '2')+' CATALOGUE_REQUESTS=43' in log
        logs[mode]=dict(pid=pid,sha256=H(raw(f)))
    assert len({q['pid'] for q in logs.values()})==3
    x,y=[read(b/(t+'-'+m)/'decision.json') for m in ['resume','continuous']]
    lhs,rhs=b/t,b/(t+'-single')
    ls,rs=ledger(lhs),ledger(rhs)
    assert len(ls)==len(rs)
    assert diff(x,y)<={'grids','trace','phases','results','reviews'}
    clocks=[];excluded=[]
    for directory,r in [(lhs,x),(rhs,y)]:
        row,=r['results']
        review=row['pixelAndExternalVetting']
        assert review['field']['status']=='UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK'
        screens=review['pixels']
        assert len(screens)==2
        for z,info in zip(screens,read(root/'IMAGES.json')['rows'][-2:],strict=True):
            f=base/'tpf'/z['targetPixelUri'].split('/')[-1]
            assert z['targetPixelSha256']==H(raw(f)) and z['status']=='NEAR_TARGET'
            screen,control=info['independent_reader']
            assert int(info['sector'])==z['sector'] and z['transitWindows']==screen['events'] and z['controlWindows']==control['events']
            assert math.isclose(screen['offset'],z['centroidOffsetPixels'],abs_tol=1e-10)
            assert z['controlCentroidOffsetPixels']==control['offset']==None
        file,=directory.rglob('public-review-time-v1-1')
        digest,stamp,h=file.read_text().splitlines()
        assert H((digest+'\n'+stamp).encode())==h and int(stamp)==row['reviewedAt']
        clocks.append(stamp)
        proof,=[p for p in (directory/'hunter-unpromoted-v1').rglob('*.json') if read(p)['reviewLane']=='PREHISTORY_CANDIDATE_RAW']
        evidence=read(proof)['diagnostic']
        assert proof.stem==H(raw(proof)) and proof.stem in r['reviews']
        assert H(evidence['candidateRawJson'].encode())==evidence['candidateBytesSha256']
        assert json.loads(evidence['candidateRawJson'])==row
        receipt,=[s for s in r['trace']['lanes'] if s['lane']=='PREHISTORY_CANDIDATE']
        assert receipt['detail']['candidateProofSha256']==proof.stem and receipt['detail']['candidateBytesSha256']==evidence['candidateBytesSha256']
        cache=list(directory.rglob('vetting-*.json'))
        assert len(cache)==3
        assert {read(p)['checkpointKey']:read(p) for p in cache}=={q['checkpointKey']:q for q in [*screens,review['field']]}
        excluded.append({str(p.relative_to(directory)) for p in [file,proof,*cache]})
    assert {q:h for q,h in ls.items() if q not in excluded[0]}=={q:h for q,h in rs.items() if q not in excluded[1]}
    def scientific(v):
        if isinstance(v,list):return [scientific(q) for q in v]
        if isinstance(v,dict):return {k:scientific(q) for k,q in v.items() if k not in ('reviewedAt','checkedAtMillis')}
        return v
    assert scientific(x['results'])==scientific(y['results'])
    assert len(x['reviews'])==len(y['reviews'])==9 and len(set(x['reviews'])&set(y['reviews']))>=8
    workkeys={'spentWork','attemptWorkSpent','workChunkRenewals'}
    for l,r in zip(x['grids'],y['grids'],strict=True):assert diff(l,r)<=workkeys
    assert diff(x['trace'],y['trace'])<={'lanes','transitions'}
    changes=set()
    for l,r in zip(x['trace']['lanes'],y['trace']['lanes'],strict=True):
        if l==r:continue
        assert diff(l,r)=={'detail'}
        permitted={'GRID_RETURNED_COMPLETE':workkeys,'RETURNED_REVIEW':{'reviewBytesSha256','canonicalReviewSha256'},
                    'CANDIDATE_RETURNED':{'candidateBytesSha256','candidateProofSha256'}}
        assert diff(l['detail'],r['detail'])<=permitted[l['status']]
        changes.add((l['pass'],l['lane'],l['status']))
    for l,r in zip(x['trace']['transitions'],y['trace']['transitions'],strict=True):
        if l!=r:assert diff(l,r)=={'detailSha256'} and (l['pass'],l['lane'],l['status']) in changes
    audits=[audit(work,base,'integrated',m) for m in ('resume','continuous')]
    assert diff(*audits)<={'decision','spatial'}
    return dict(processes=logs,files=len(ls),byte_identical=sum(ls[k]==rs.get(k) for k in ls),
        times_and_related_records_checked=5,no_orphan_review=True,precrash_seals_reused=4,clock_tests=True,
        scientific_result_equal=True,second_readback=audits[1]['decision'],readback=audits[0],
        field_status=x['results'][0]['pixelAndExternalVetting']['field']['status'],
        screens=x['results'][0]['pixelAndExternalVetting']['pixels'])
if __name__=='__main__':print(json.dumps(run(*map(Path,sys.argv[1:])),allow_nan=False,indent=2))
