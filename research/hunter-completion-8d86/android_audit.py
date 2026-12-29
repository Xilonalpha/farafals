"""Independent reader of public offline Runner evidence. Supply original pairs.txt inputs."""
import struct,hashlib,zlib,sys,json,math
from pathlib import Path
import numpy as np
from audit_pairs import here,fits,flatten,solve,kernel,identity,reference,prepared,H,read,raw
from reconstruct import classify_local_grid
if not __debug__: raise RuntimeError('Assertions required')
def grid(root,g,fold,a):
    n=g['requestedGridPoints']
    assert n==g['completedGridPoints'] and not g['remainingGridPoints'] and g['executed']
    r,c=g['orderedScoreReadback'],g['windowCountCheckpointEvidence']
    assert not r['calibrationEligible'] and not c['calibrationEligible']
    assert r['completeSearchFamilyMaximum'] is None and c['rankableStatistic'] is None
    h=c['rawStatusArchive']
    sm,sc=r['commitManifestSha256'],r['spectrumBytesSha256']
    wc,ws=h['statusCommitSha256'],h['statusBytesSha256']
    ident=H(f'HUNTER_BLS_RETAINED_RAW_V1\n{sm}\n{sc}'.encode())
    wid=H(f'HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n{ident}\n{wc}\n{ws}'.encode())
    assert ident==r['rawArchive']['identitySha256']==h['scoreArchiveIdentitySha256'] and wid==h['identitySha256']
    def fetch(label,key):
        return raw(root/('ordered-'+label+'-v1')/key[:2]/(key+'.bin'))
    b=fetch('grid',ident);u=fetch('window-counts',wid)
    m,score=b[:108],b[108:]
    assert len(b)==108+8*n and len(u)==104+12*n and H(m)==sm==c['scoreManifestSha256']
    assert H(score)==sc and H(u[:104])==wc and H(u[104:])==ws
    assert H(m[:76])==m[76:].hex() and H(u[:72])==u[72:104].hex()
    key,num,done,idx,peak,_,_,_,crc=struct.unpack('>32siiidiidq',m[:76])
    assert num==done==n and zlib.crc32(score)==crc
    head=key+struct.pack('>i',n)
    ordered=hashlib.sha256(b'HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n'+head)
    chain=hashlib.sha256(b'HUNTER_BLS_WINDOW_COUNT_ORDER_V1\n'+head).digest()
    for i in range(n):
        word=struct.pack('>i',i)+score[8*i:8*i+8]
        ordered.update(word)
        chain=hashlib.sha256(chain+word+u[104+12*i:116+12*i]).digest()
    assert ordered.hexdigest()==r['ordinalScoreSha256'] and chain.hex()==c['statusOrderSha256']
    assert u[:72]==b'HWC1'+bytes.fromhex(sm)+struct.pack('>i',n)+chain
    lo,hi=g['minimumDays'],g['maximumDays']
    step=(math.log(hi)-math.log(lo))/(n-1)
    periods=np.array([hi*math.exp(-j*step) for j in range(n)])
    periods[-1]=lo
    power,count=solve(fold,a,g['phaseBins'],periods)
    stored=np.frombuffer(score,dtype='>f8')
    number=np.frombuffer(u,dtype='>i4',offset=104).reshape(n,3)
    assert np.array_equal(number[:,0],count) and not number[:,1:].any()
    assert count.sum()==c['finiteInformationWindows'] and np.allclose(stored,power,rtol=1e-10,atol=1e-18)
    state=classify_local_grid(stored.tolist(),number.tolist(),idx,peak,g['phaseBins']*g['maxWidthBins'])
    for category in ('positiveFiniteOrdinals','estimableZeroOrdinals','noEstimableWindowOrdinals'):
        assert c[category]==state[category]
    if peak>0:
        assert power.argmax()==stored.argmax()==r['firstMaximumOrdinal']==idx
        assert stored.max()==peak==g['maximumBlsSignalResidue']
        assert math.isclose(periods[idx],g['winnerPeriodDays'],rel_tol=1e-13)
    else:
        assert r['firstMaximumOrdinal'] is None and r['engineRawMaximumConvention']==0
        assert r['rawMaximumStatus']=='ALL_ZERO_ENGINE_CONVENTION_ESTIMABILITY_UNAVAILABLE'
        assert g['maximumBlsSignalResidue'] is None
        assert all(g[k] is None for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours','winnerDepthPpm'))
        # Numerical parity alone is insufficient to upgrade an absent window to zero.
        assert not np.any(power>1e-18)
    spread=power.std()
    sde=(power.max()-power.mean())/spread if spread>1e-12 and power.max()>power.mean() else 0.0
    delta=float(abs(sde-g['uncensoredBlsSde']))
    assert delta<1e-9
    out=dict(band=g['band'],periods=n,finite=int(count.sum()),peak=peak,sde=g['uncensoredBlsSde'],
             max_abs=float(np.max(abs(power-stored))),sde_error=delta)
    if peak==0: out['localGridState']=state
    return out
def check(root,archive,tic,fold):
    case=root/str(tic)
    data=read(case/'decision.json')
    first=read(case/'yield.json')
    assert first['status']==('YIELDED' if tic!=388104525 else 'UNRESOLVED_NASA_TOI') and data['plan']==first['plan'] and tic==data['tic']==first['tic']
    assert not data['promotion'] and not data['fullWorker'] and data['fap'] is None
    lines=[x for x in (here/'pairs.txt').read_text().splitlines() if x.split()[0]==str(tic)]
    left,right=[x.split() for x in lines]
    original=read(archive/'pairs'/f'{tic}-0-0.0.json')
    a=flatten(fits(left)[0],None)
    assert len(flatten(fits(right)[0],None)[0])==original['NB']
    cap=case/'hunter-replay-pair'
    sha,content=raw(cap/'research-progress-v1').split(b'\n',1)
    assert H(content)==sha.decode()
    state=json.loads(content)
    assert state['tic']==tic and state['plan']==data['plan']==H(('\n'.join(lines)+'\n'+state['abi']).encode())
    assert state['abi']==original['abi'][0] and state['fits']=={Path(x[3]).name:x[2] for x in [left,right]}
    assert sum(x['bytes'] for x in state['files'])==state['bytes']<state['cap']
    paths=set()
    for x in state['files']:
        p=x['path']
        assert p not in paths and not Path(p).is_absolute() and '..' not in Path(p).parts
        paths.add(p)
        source=next((Path(q[3]) for q in (left,right) if p=='fits/'+q[2]+'.fits'),cap/p)
        assert H(raw(source))==x['sha256'] and source.stat().st_size==x['bytes']
    coherent=[]
    for rev,item in state['coherent'].items():
        assert item['path'] in paths and item['reviewReceiptSha256']==rev
        b=raw(cap/item['path'])
        magic,n,d,origin,f0,df=struct.unpack('>4siiddd',b[:36])
        assert magic==b'COH1' and n==item['records'] and f0>0 and df>0 and 0<d<256
        assert np.all(np.frombuffer(b,dtype='>f8',offset=36,count=d)>0)
        rows=list(struct.iter_unpack('>dqq',b[36+8*d:]))
        assert len(rows)==n and all(math.isfinite(v) and v>=0 and 0<=f<=512*d and z==0 for v,f,z in rows)
        assert sum(r[1] for r in rows)==item['finite'] and max(r[0] for r in rows)==item['maximum']
        coherent.append([n,item['maximum']])
    checks=0
    v=prepared(a)
    for journal,rank in state['ranks'].items():
        assert rank['preparedInputSha256']==identity(a)==original['prepared']
        assert len(rank['sidecars'])==rank['requestedRanks']==12 and rank['unresolvedRanks']==0
        for i,s in enumerate(rank['sidecars']):
            assert s['path'] in paths and H(raw(cap/s['path']))==s['sha256']
            row=read(cap/s['path'])
            assert row['rankJournalIdentitySha256']==journal and row['rank']==s['rank']==i+1
            assert H(row['aSealPayload'].encode())==row['aSealSha256']==s['aSealSha256']
            assert H(row['originalResearchReceiptPayload'].encode())==row['originalResearchReceiptSha256']
            p=original['nominees'][i]
            bits=lambda f:str(struct.unpack('>q',struct.pack('>d',f))[0])
            assert bits(p)==row['trialPeriodBits']
            expected=list(map(bits,reference(v,p,False)[0]))
            assert expected==row['originalRawWords']==row['legacyRawWords'] and expected[0]==row['rawScoreBits']
            checks+=1
    grids=[]
    if data['status']=='A_BELOW_THRESHOLD':
        assert len(data['grids'])==4 and checks==12 and coherent
        assert set(data['reviews'])=={H(raw(f)) for f in (case/'hunter-unpromoted-v1').rglob('*.json')}
        assert set(state['coherent'])<=set(data['reviews'])
        grids=[grid(case/'hunter-target-outcomes-v1',g,fold,a) for g in data['grids']]
    else:
        assert data['status']=='UNRESOLVED_NASA_TOI' and tic==388104525
    print(tic,data['status'],len(grids),checks,file=sys.stderr)
    return dict(tic=tic,status=data['status'],decision=H(raw(case/'decision.json')),ledger=H(content),
                grids=grids,jni_ranks=checks,coherent_records_and_maxima=coherent,reviews=len(data.get('reviews',[])))
if __name__=='__main__':
    work,archive,output=map(Path,sys.argv[1:])
    fold=kernel(work/'fold.so')
    rows=[check(output/'android',archive,i,fold) for i in (167549764,260371854,279090383,350843855,388104525)]
    report=dict(cases=rows,periods=sum(g['periods'] for row in rows for g in row['grids']),
                finite=sum(g['finite'] for row in rows for g in row['grids']),jni=sum(row['jni_ranks'] for row in rows),
                full_worker=False,terminal_family_statistic=None,calibration_eligible=False)
    (output/'ANDROID.json').write_text(json.dumps(report,indent=2,allow_nan=False)+'\n')
