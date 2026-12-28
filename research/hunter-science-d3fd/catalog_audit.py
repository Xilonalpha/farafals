"""Independently read two complete passes for the public redetection."""
import sys,json,hashlib,struct,math
from pathlib import Path
import numpy as np
from verify import root,fits,flatten,solve,kernel,prepared,identity,reference,read,H,raw
from physical import sector,mask
from android_audit import grid
from refits import ranks,coherent
old=root.parent/'hunter-completion-8d86'
def harmonic(obs,p,e,h):
    t,y,s=obs
    # Weighted direct least squares on original flux. No normal equations.
    phase=(t-t[0])*2*np.pi/p
    inside=abs((t-e+p/2)%p-p/2)<h/48
    def loss(cols):
        design=np.column_stack(cols+[np.ones(len(t))])/s[:,None]
        target=(y-np.median(y))/s
        coeff,_,rank,_=np.linalg.lstsq(design,target,rcond=None)
        assert rank==len(cols)+1
        return float(np.sum((target-design@coeff)**2))
    return (loss([inside])-loss([np.sin(phase),np.cos(phase)]))/2
def audit(work,out,section='catalog',mode='continuous'):
    assert section in ['catalog','integrated'] and mode in ['resume','continuous']
    base=out/section/('388104525-single' if mode=='continuous' else '388104525')
    single=out/section/('388104525-'+mode)/'decision.json'
    d=read(single)
    assert d['status']=='A_BELOW_THRESHOLD' and d['tic']==388104525 and not d['promotion']
    assert d['trace']['completeFamilyMaximum'] is None and d['fap'] is None and not d['fullWorker']
    assert d['trace']['declaredPasses']==2 and d['unvetted']['pass']==2
    lane={(l['pass'],l['lane']):l for l in d['trace']['lanes']}
    assert len(lane)==len(d['trace']['lanes'])
    assert lane[1,'PASS_BRANCH_END']['status']=='RESIDUAL_CONTINUES'
    assert lane[2,'PASS_BRANCH_END']['detail']['reason']==d['status']
    cand=lane[1,'PREHISTORY_CANDIDATE']['detail']
    assert cand['catalogDisposition']=='TCE_REDETECTED' and not cand['alertEligible']
    lines=[l for l in (old/'pairs.txt').read_text().splitlines() if l.startswith('388104525 ')]
    left,right=[fits(l.split())[0] for l in lines]
    a,b=flatten(left,None),flatten(right,None)
    r,=d['results']
    assert r['nA']==len(a[0]) and r['nB']==len(b[0])
    p,e,h=[r[k] for k in ('period','epoch','duration')]
    m=lane[1,'RESIDUAL_CONTINUATION']['detail']
    assert m['mask']==dict(periodDays=p,epochBtjd=e,durationHours=h)
    box=dict(m['mask'],depthPpm=r['depth'])
    ar,br=mask(a,p,e,h),mask(b,p,e,h)
    assert [len(ar[0]),len(br[0])]==[m['remainingA'],m['remainingB']]
    hits=[sector(b,box,z) for z in [0,.25,.5,.75]]
    assert hits[0]==(r['B_covered'],r['B_supported']) and all(n and not k for n,k in hits[1:])
    hs=[harmonic(x,p,e,h) for x in (left,right)]
    declared=lane[1,'HARMONIC_MODEL_REVIEW']['detail']
    assert np.allclose(hs,[r['harmonicMinusBoxWhiteLogLikelihood'] for r in declared['sectors']],atol=1e-8,rtol=1e-10)
    assert max(hs)<0 and not declared['alternativeSearchTriggered']
    parent=base/'hunter-replay-pair'
    sha,content=raw(parent/'research-progress-v1').split(b'\n',1)
    state=json.loads(content)
    assert H(content)==sha.decode() and state['tic']==d['tic']
    snapshot=H(raw(out/(section+'-data.json')))
    assert state['plan']==d['plan']==H((snapshot+'\n'.join(lines)+'\n'+state['abi']).encode())
    paths=set()
    for item in state['files']:
        f=Path(item['path'])
        assert not f.is_absolute() and '..' not in f.parts and f not in paths
        paths.add(f)
        assert H(raw(parent/f))==item['sha256'] and (parent/f).stat().st_size==item['bytes']
    assert sum(x['bytes'] for x in state['files'])==state['bytes']<state['cap']
    assert set(d['reviews'])=={H(raw(f)) for f in (base/'hunter-unpromoted-v1').rglob('*.json')}
    fold=kernel(work/'fold.so')
    grids=[dict(grid(base/'hunter-target-outcomes-v1',g,fold,a if g['pass']==1 else ar),search_pass=g['pass']) for g in d['grids']]
    assert len(grids)==7
    joint=coherent(a,b,base)
    trial=[]
    assert len(state['ranks'])==2
    for i,(x,y,record) in enumerate([(a,b,r),(ar,br,d['unvetted'])],1):
        block,=[v for v in state['ranks'].values() if v['preparedInputSha256']==identity(x)]
        v=prepared(x)
        rows=record['astropyBls']['trialOutcomes']
        assert len(rows)==len(block['sidecars'])==block['requestedRanks']==12 and not block['unresolvedRanks']
        for k,(fit,side) in enumerate(zip(rows,block['sidecars'],strict=True),1):
            evidence=read(parent/side['path'])
            assert k==evidence['rank']==fit['rank']==side['rank']
            assert H(evidence['aSealPayload'].encode())==evidence['aSealSha256']==side['aSealSha256']
            assert H(evidence['originalResearchReceiptPayload'].encode())==evidence['originalResearchReceiptSha256']
            bits=lambda f:str(struct.unpack('>q',struct.pack('>d',f))[0])
            assert bits(fit['trialPeriodDays'])==evidence['trialPeriodBits']
            words=list(map(bits,reference(v,fit['trialPeriodDays'],False)[0]))
            assert words==evidence['originalRawWords']==evidence['legacyRawWords']
        trial.append(ranks(x,y,fold,rows,True))
    alternate=ranks(ar,br,fold,d['unvetted']['alternateRankOutcomes'],False)
    data=read(out/(section+'-data.json'))
    assert len(r['tceCompared'])==len(data['dv'])-1==38
    for q in r['tceCompared']:
        line=data['dv'][q['url']]
        assert H(line.encode())==q['sha256']
        header=json.loads(line)['DV Data Header']
        assert [header[k] for k in ('TPERIOD','TEPOCH','TDUR')]==[q[k] for k in ('periodDays','epochBtjd','durationHours')]
    assert len(set(q['url'] for q in r['tceCompared']))==38
    assert len(r['confirmedPlanetCompared'])==0 and any(x and x[0].get('pl_tranmid_systemref')=='HJD' for x in data['tap'].values())
    return dict(decision=H(raw(single)),catalog_snapshot=snapshot,ledger=H(content),records=len(paths),
        period=p,epoch=e,duration=h,depth_ppm=r['depth'],B_covered_supported_and_controls=hits,
        harmonic_minus_box=hs,coherent=joint,grids=grids,
        periods=sum(x['periods'] for x in grids),finite_windows=sum(x['finite'] for x in grids),
        refits=trial,alternate_residual=alternate,mask=m['maskBasis'],retained=[len(ar[0]),len(br[0])],
        catalog=lane[1,'CATALOG_ASSOCIATION']['detail'],tce_matches=len(r['tceMatches']),
        predating_B=sum(x['catalogFitPredatesHoldout'] for x in r['tceMatches']),
        timing_HJD_used_as_TDB=False,candidate=cand['catalogDisposition'],alert=False,
        spatial=lane[1,'SPATIAL_AND_EXTERNAL_VETTING']['detail'],residual_status=d['status'],
        full_worker=False,terminal_family_statistic=None)
if __name__=='__main__':print(json.dumps(audit(*map(Path,sys.argv[1:])),allow_nan=False,indent=2))
