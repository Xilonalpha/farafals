"""Second reduction of the Runner's common-depth and alternative fits."""
from audit_pairs import np,math,sys,Path,here,read,raw,H,flatten,fits,solve,kernel,sector_check,sector,json
import struct
def coherent(a,b,base):
    f,=base.glob('hunter-replay-pair/coherent-original-grid-v1/*/*.bin')
    packet=raw(f)
    rev={read(p)['reviewLane']:read(p)['diagnostic'] for p in (base/'hunter-unpromoted-v1').rglob('*.json')}
    z=rev['COHERENT_A_ONLY_NOMINATION']
    hold=rev['COHERENT_FIXED_B_REVIEW']['heldout']['baseline']
    assert H(packet)==f.stem
    magic,n,d,origin,f0,df=struct.unpack('>4siiddd',packet[:36])
    t,y,s=a
    assert magic==b'COH1' and d==1 and origin==t[0] and n==z['trialPeriods']
    duration,=struct.unpack('>d',packet[36:44])
    assert duration==z['seedDurationHours']/24
    rows=list(struct.iter_unpack('>dqq',packet[44:]))
    assert len(rows)==n
    split=t.searchsorted((t[0]+t[-1])/2)
    best=(-1.,);err=0.
    for i,(expected,finite,bad) in enumerate(rows):
        freq=f0+i*df
        bins=np.floor(np.remainder((t-t[0])*freq,1)*512).astype(int)
        width=math.floor(duration*freq*512+.5)
        inf=np.zeros(512)
        coef=np.zeros(512)
        valid=np.ones(512,dtype=bool)
        for sl in [slice(None,split),slice(split,None)]:
            weights=(1/s[sl])/s[sl]
            r=y[sl]
            def intervals(value):
                folded=np.bincount(bins[sl],weights=value,minlength=512)
                # Independent direct sums on circular intervals rather than a prefix scan.
                return np.lib.stride_tricks.sliding_window_view(np.r_[folded,folded[:width-1]],width).sum(1)
            sw=weights.sum()
            part=intervals(weights)
            valid&=(part>0)&(part<sw)
            inf+=part*(1-part/sw)
            coef-=intervals(weights*(r-np.average(r,weights=weights)))
        assert valid.sum()==finite and not bad
        q=np.zeros(512)
        q[valid]=np.maximum(coef[valid],0)**2/inf[valid]
        j=int(q.argmax())
        assert np.isclose(q[j],expected,atol=1e-8,rtol=1e-10)
        err=max(err,float(abs(q[j]-expected)))
        if q[j]>best[0]:best=(q[j],1/freq,t[0]+(j+.5*width)/512/freq,width/512/freq*24,coef[j]/inf[j]*1e6)
    assert np.allclose(best,[z[k] for k in ('rawMaximumConditionalWhiteGain','periodDays','epochBtjd','durationHours','depthPpm')],rtol=1e-10,atol=1e-9)
    assert sector(b,z,0)==(hold['covered'],hold['supported'])
    assert max(sector(b,z,q)[1] for q in (.25,.5,.75))==hold['control']
    return dict(n=n,templates=sum(r[1] for r in rows),gain_error=err,peak=float(best[0]),B=hold)
def ranks(a,b,fold,rows,native):
    periods=np.array([r['trialPeriodDays'] for r in rows])
    if not native:
        score,count=solve(fold,a,256,periods)
        assert np.allclose(score,[r['discoveryScore']['rawScore'] for r in rows],atol=1e-18,rtol=1e-10)
        assert np.array_equal(count,[r['discoveryScore']['estimableTemplateWindows'] for r in rows])
    tested=controls=0
    for i,r in enumerate(rows,1):
        assert r['rank']==i and H(r['aSealPayload'].encode())==r['aSealSha256']
        seal=json.loads(r['aSealPayload'])
        assert seal['row']==r['discoveryScore'] and not seal['row']['usesHoldoutFlux']
        x=r.get('box')
        if not x:continue
        if native:
            box=dict(x,depthPpm=x['relativeDepth']*1e6)
            keys=['coveredB','supportedB','controlB','fixedBStatus']
        else:
            box=dict(x,periodDays=x['trialPeriodDays'])
            keys=['holdoutCovered','holdoutSupported','holdoutControlHits','holdoutStatus']
        measured=dict(zip(['covered','supported','control','status'],[x[k] for k in keys]))
        measured['controls']=x['B_phaseControls']
        status=sector_check(b,box,measured)
        tested+=1
        controls+=int(status=='CONTROL_ALERT')
    return dict(requested=len(rows),with_box=tested,B_alerts=controls)
def pre_catalog(a,b,base,fold):
    # No terminal/outcome record exists. Read surviving files directly.
    folder,=base.glob('public-trials-*')
    reviews=[read(p) for p in (base/'hunter-unpromoted-v1').rglob('*.json')]
    for p in (base/'hunter-unpromoted-v1').rglob('*.json'):assert H(raw(p))==p.stem
    short={z['diagnostic']['minimumDays']:z['diagnostic'] for z in reviews if z['reviewLane']=='SHORT_PERIOD'}
    lo=.6
    hi=min(a[0][-1]-a[0][0],b[0][-1]-b[0][0])/2
    output=[]
    for name,l,h,bins in [('ab',lo,hi,256),('dense-review-ab',lo,hi,512),
                           ('short-ab',.35,.6,256),('ultra-ab',.2,.35,256)]:
        def part(ext):return raw(folder/('1-'+name+'.spectrum'+ext))
        m=part('')
        assert len(m)==108 and H(m[:76])==m[76:].hex()
        n,done,idx,peak=struct.unpack('>iiid',m[32:52])
        assert n==done and 1<n<100000
        cm=part('.window-commit-'+H(m))
        assert H(cm[:72])==cm[72:].hex() and cm[:40]==b'HWC1'+bytes.fromhex(H(m))+struct.pack('>i',n)
        scores,counts=part('.scores'),part('.window-counts')
        assert len(scores)==8*n and len(counts)==12*n
        ident=H(f'HUNTER_BLS_RETAINED_RAW_V1\n{H(m)}\n{H(scores)}'.encode())
        wid=H(f'HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n{ident}\n{H(cm)}\n{H(counts)}'.encode())
        for label,key,payload in [('grid',ident,m+scores),('window-counts',wid,cm+counts)]:
            assert raw(base/'hunter-target-outcomes-v1'/('ordered-'+label+'-v1')/key[:2]/(key+'.bin'))==payload
        step=(math.log(h)-math.log(l))/(n-1)
        periods=np.array([h*math.exp(-j*step) for j in range(n)])
        periods[-1]=l
        power,count=solve(fold,a,bins,periods)
        stored=np.frombuffer(scores,dtype='>f8')
        support=np.frombuffer(counts,dtype='>i4').reshape(n,3)
        assert np.array_equal(support[:,0],count) and not support[:,1:].any()
        assert np.allclose(stored,power,rtol=1e-10,atol=1e-18) and power.argmax()==idx==stored.argmax()
        assert stored.max()==peak
        sde=float((power.max()-power.mean())/power.std())
        if l<.6:ref=short[l]['dominantTrial']['uncalibratedSde']
        elif bins==512:ref=next(z['diagnostic']['uncalibratedSde'] for z in reviews if z['reviewLane']=='DENSE_PHASE_A_ONLY_NOMINATION')
        else:ref=next(z['diagnostic']['seedUncalibratedSde'] for z in reviews if z['reviewLane']=='COHERENT_A_ONLY_NOMINATION')
        assert abs(sde-ref)<1e-9
        output.append(dict(file=name,periods=n,finite=int(count.sum()),peak=peak,sde=sde,max_error=float(np.max(abs(stored-power)))))
    return output
def run(work,root):
    fold=kernel(work/'fold.so')
    out=[]
    for tic in (167549764,260371854,279090383,350843855,388104525):
        base=root/'android'/str(tic)
        a,b=[flatten(fits(l.split())[0],None) for l in (here/'pairs.txt').read_text().splitlines() if l.startswith(str(tic)+' ')]
        d=read(base/'decision.json')
        record=dict(tic=tic,coherent=coherent(a,b,base))
        if d['status']=='A_BELOW_THRESHOLD':
            u=d['unvetted']
            record['K']=ranks(a,b,fold,u['alternateRankOutcomes'],False)
            record['JNI']=ranks(a,b,fold,u['astropyBls']['trialOutcomes'],True)
        else:
            assert d['status']=='UNRESOLVED_NASA_TOI'
            record['pre_catalog_spectra']=pre_catalog(a,b,base,fold)
        out.append(record)
    return dict(refits=out,terminal=None,promotion=False)
if __name__=='__main__':print(json.dumps(run(*map(Path,sys.argv[1:])),allow_nan=False,indent=2))
