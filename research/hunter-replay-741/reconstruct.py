"""Separate reader for the public numerical replay. Run with normal Python 3."""
import hashlib
import json
import math
from pathlib import Path
import struct
import sys
import zlib

if not __debug__:
    raise RuntimeError("verification requires assertions enabled")
H = lambda b: hashlib.sha256(b).hexdigest()
raw = lambda p: p.read_bytes()
def read(p):
    def unique(pairs):
        assert len(set(k for k,v in pairs)) == len(pairs)
        return dict(pairs)
    return json.loads(raw(p), object_pairs_hook=unique, parse_constant=lambda v: 1/0)

def archive(root, folder, ident):
    return raw(root/folder/ident[:2]/(ident+'.bin'))

def classify_local_grid(values, statuses, first_maximum_ordinal, peak, max_windows):
    """Independent classification of exact score and status words.
    No window is structural absence; a finite zero is measured; invalid or
    unknown ordinals never establish a complete local maximum or FAP.
    """
    assert len(values)==len(statuses)>0 and max_windows>0
    positive=zero=absent=0
    for v,(finite,nonrep,flag) in zip(values,statuses,strict=True):
        assert math.isfinite(v) and v>=0 and 0<=finite<=max_windows
        assert flag==nonrep==0 and (v==0 or finite>0)
        if v>0: positive+=1
        elif finite>0: zero+=1
        else: absent+=1
    assert max(values)==peak
    if positive:
        assert first_maximum_ordinal==next(i for i,v in enumerate(values) if v==peak)
        state='MEASURED_POSITIVE_RAW_MAXIMUM'
        local=peak
    else:
        # HunterScorePrefix uses -1 when no strictly positive peak exists.
        assert peak==0 and first_maximum_ordinal==-1
        state='MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM' if zero else 'NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM'
        local=0.0 if zero else None
    return dict(local_score_status=state,local_raw_maximum=local,
                positiveFiniteOrdinals=positive,estimableZeroOrdinals=zero,noEstimableWindowOrdinals=absent)

def verify_grid(root, s, with_status=False):
    name, w, fit, order, counts = (s[k] for k in ('lane','window','fit','order','counts'))
    n = w['gridPoints']
    assert n == order['evaluatedOrdinals'] == counts['evaluatedOrdinals']
    sm = order['commitManifestSha256']
    sc = order['spectrumBytesSha256']
    ident = H(f'HUNTER_BLS_RETAINED_RAW_V1\n{sm}\n{sc}'.encode())
    data = archive(root,'ordered-grid-v1',ident)
    wc = counts['statusCommitSha256']
    ws = counts['statusBytesSha256']
    wid = H(f'HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n{ident}\n{wc}\n{ws}'.encode())
    windows = archive(root,'ordered-window-counts-v1',wid)
    m, scores = data[:108], data[108:]
    u, statuses = windows[:104], windows[104:]
    assert len(scores)==8*n and len(statuses)==12*n
    assert H(m)==sm==counts['scoreManifestSha256'] and H(scores)==sc
    assert H(u)==wc and H(statuses)==ws
    assert data == raw(root/name)+raw(root/(name+'.scores'))
    assert windows == raw(root/(name+'.window-commit-'+sm))+raw(root/(name+'.window-counts'))
    assert H(m[:76])==m[76:].hex() and H(u[:72])==u[72:].hex()
    key, grid, done, index, peak, start, width, depth, crc = struct.unpack('>32siiidiidq',m[:76])
    assert grid==done==n and key.hex()==s['key'] and zlib.crc32(scores)==crc
    head = key + struct.pack('>i',n)
    ordered=hashlib.sha256(b'HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n'+head)
    chain=hashlib.sha256(b'HUNTER_BLS_WINDOW_COUNT_ORDER_V1\n'+head).digest()
    values=struct.unpack('>'+str(n)+'d',scores)
    total=0.0
    finite=0
    for i,(v,status) in enumerate(zip(values,struct.iter_unpack('>iii',statuses),strict=True)):
        f,bad,flag=status
        assert math.isfinite(v) and v>=0 and 0<=f<=(25600 if name=='dense' else 6400)
        assert flag==bad==0 and (v==0 or f>0)
        finite+=f
        word=struct.pack('>id',i,v)
        ordered.update(word)
        chain=hashlib.sha256(chain+word+struct.pack('>iii',*status)).digest()
        total+=v
    assert ordered.hexdigest()==order['ordinalScoreSha256']
    assert chain.hex()==counts['statusOrderSha256']
    assert u[:72]==b'HWC1'+bytes.fromhex(sm)+struct.pack('>i',n)+chain
    assert finite==counts['finiteInformationWindows'] and counts['unknownOrdinals']==counts['untrustworthyOrdinals']==0
    assert max(values)==peak==fit['maximumSignalResidue']==order['rawMaximumSignalResidue']
    assert index==order['firstMaximumOrdinal']
    state=classify_local_grid(values,list(struct.iter_unpack('>iii',statuses)),index,peak,
                              25600 if name=='dense' else 6400)
    for category in ('positiveFiniteOrdinals','estimableZeroOrdinals','noEstimableWindowOrdinals'):
        assert counts[category]==state[category]
    mean=total/n
    var=0.0
    for x in values:
        var+=(x-mean)*(x-mean)
    std=math.sqrt(var/n)
    assert fit['uncensoredSde']==((peak-mean)/std if std>1e-12 and peak>mean else 0.0)
    # The JVM and local libm can differ in the last bit of exp().
    def period(i):
        if i==0: return w['maximum']
        if i==n-1: return w['minimum']
        return w['maximum']*math.exp(-i*((math.log(w['maximum'])-math.log(w['minimum']))/(n-1)))
    top=sorted(range(n),key=lambda j:-values[j])[:12]
    for j,item in zip(top,fit['periodogram'],strict=True):
        assert values[j]==item['signalResidue'] and math.isclose(period(j),item['periodDays'],rel_tol=3e-15)
    return (peak,state) if with_status else peak

def vet(v,pass_id):
    if v is None: return
    for side in ['A','B']:
        shape=v['shape'+side]
        oe, sec=shape['oddEvenSigmaDiff'],shape['secondarySnr']
        assert v['vetoPass'+side]==(oe is not None and 0<=oe<=3 and sec is not None and sec<3)
    b=v['holdout']['baseline']
    ok=(b['status']=='REPEATED' and b['covered']>=(3 if pass_id==1 else 4) and
        b['covered']==b['supported'] and b['control']==0 and len(b['controls'])==3 and
        all(c['covered']>0 for c in b['controls']))
    assert v['repeat']==ok

def record(root,case,pass_id):
    a=read(root/'discovery.json')
    b=read(root/'validation.json')
    assert H(raw(root/'discovery.json'))==b['discoverySha']
    assert (a['case'],a['pass'])==(case,pass_id)
    assert b['rank'] is None and b['fap'] is None and b['fullWorker'] is False
    assert [s['lane'] for s in a['scans']]==['standard','short','ultra','dense']
    checked={s['lane']:verify_grid(root,s,with_status=True) for s in a['scans']}
    maxima={lane:pair[0] for lane,pair in checked.items()}
    std=a['scans'][0]['fit']
    assert [r['trial'] for r in a['native']]==[i['periodDays'] for i in std['periodogram']]
    assert [r['trial'] for r in a['fixed']]==std['shadowRegionTrials']
    assert len(b['nativeB'])==len(a['native']) and len(b['fixedB'])==len(a['fixed'])
    native=[]
    for r in a['native']:
        t=r['status']
        assert list(map(int,r['words']))==t['legacyRawWords']
        values=[struct.unpack('>d',struct.pack('>q',int(w)))[0] for w in r['words']]
        assert len(values)==7 and values[0]==values[-1]==t['rawScore']
        c=t['counts']
        assert c['nonrepresentable']==0
        assert c['finiteInformation']+c['noInformation']==c['opportunities']
        assert c['eligibleDip']+c['brightOnly']==c['finiteInformation']
        native.append(values[0])
    maxima['jni']=max(native,default=None)
    fixed=[]
    for r in a['fixed']:
        f=r['fit']
        assert f['fixedTrialNonrepresentableWindows']==0
        if f['fixedTrialEstimableWindows']>0:
            fixed.append(f['maximumSignalResidue'])
    maxima['fixed']=max(fixed,default=None)
    surface=a['surface']
    maxima['coherent']=None
    if surface:
        gains=surface['maximumPositiveGain']
        assert len(gains)==a['shadow']['trialPeriods']
        assert sum(surface['finiteInformationCounts'])==a['shadow']['evaluatedFiniteInformationTemplates']
        assert not any(surface['nonrepresentableInformationCounts'])
        assert max(gains)==a['shadow']['maximumConditionalWhiteGain']
        maxima['coherent']=max(gains)
    else:
        assert not a['shadow'] or a['shadow']['maximumConditionalWhiteGain'] is None
    assert maxima==b['rawMaxima']
    for v in list(b['reviews'].values())+b['nativeB']+b['fixedB']: vet(v,pass_id)
    out=dict(id=root.name,nA=a['nA'],nB=a['nB'],periods=sum(s['window']['gridPoints'] for s in a['scans']),
             windows=sum(s['counts']['finiteInformationWindows'] for s in a['scans']),
             jni=len(native),fixed=len(fixed),maxima=maxima,sde=std['uncensoredSde'],
             shadow=(a['shadow'] or {}).get('state','NOT_APPLICABLE'),qualifiedA=b['standardQualifiedA'])
    # Preserve the historical positive-only report's byte representation.
    # A raw zero is never enough to infer an estimable null score.
    if any(v[0]==0 for v in checked.values()):
        out['localGridStates']={lane:pair[1] for lane,pair in checked.items()}
    return out, b['reviews']

def main(first,second):
    def inventory(root):
        return {str(p.relative_to(root)):H(raw(p)) for p in root.rglob('*') if p.is_file()}
    inv=inventory(first)
    assert inv==inventory(second), 'restart bytes differ'
    receipt=read(first/'complete.json')
    assert receipt['calibrationEligible'] is False and len(receipt['cases'])==7
    assert len(receipt['records'])==13
    report=dict(files=len(inv),byte_identical=True,receipt=H(raw(first/'complete.json')),results=[])
    for i,signal in enumerate(receipt['cases']):
        for p in ([1,2] if signal else [1]):
            name='case-'+str(i)+('-forced' if p==2 else '')
            folder=first/name
            assert H(raw(folder/'validation.json'))==receipt['records'][name]
            row,reviews=record(folder,i,p)
            if p==1:
                row['comparison']={}
                for method in ('standard','dense','jni','coherent'):
                    review=reviews[method]
                    if not review:
                        row['comparison'][method]=None
                        continue
                    box=review['box']
                    period=box['periodDays']
                    hit=None if not signal else (abs(period/signal['period']-1)<=.01 and
                        abs(math.remainder(box['epochBtjd']-signal['center'],period))<=signal['hours']/48)
                    row['comparison'][method]=dict(period=period,hit=hit,repeat=review['repeat'],
                        morph=review['vetoPassA'] and review['vetoPassB'],alias=review['alias'])
            report['results'].append(row)
    report['totals']={k:sum(r[k] for r in report['results']) for k in ('periods','windows','jni','fixed')}
    print(json.dumps(report,indent=2,allow_nan=False))

def extension(primary,first,second):
    inv=lambda r:{str(p.relative_to(r)):H(raw(p)) for p in r.rglob('*') if p.is_file()}
    assert inv(first)==inv(second)
    logs=read(first/'numerical.json')
    assert set(logs)=={'case-'+str(i) for i in range(7)}
    result=dict(files=len(inv(first)),byte_identical=True,receipt=H(raw(first/'numerical.json')),cases={})
    for key,trace in logs.items():
        src=primary/key
        assert trace['input']==H(raw(src/'validation.json')) and not trace['promotion']
        fit=read(src/'discovery.json')['scans'][0]['fit']
        box=fit['diagnosticBox']
        b=read(src/'validation.json')
        v=b['reviews']['standard']
        assert box==v['box']
        assert b['standardQualifiedA']==(fit['isSignificant'] and fit['distinctTransitEpochsCount']>=3
            and fit['weightingMode']=='WEIGHTED_FLUX_ERR' and fit['sde']>=6)
        reason=('BELOW_A_GATE' if not b['standardQualifiedA'] else
                'DEPTH' if v['depthGate']!='WITHIN' else
                'A_MORPHOLOGY' if not v['vetoPassA'] else
                'B_'+v['holdout']['baseline']['status'] if not v['repeat'] else
                'B_MORPHOLOGY' if not v['vetoPassB'] else 'ALIAS' if v['alias'] else 'NUMERIC_GATE_PASSED')
        assert trace['numeric']==reason
        info=dict(numeric=reason,B=v['holdout']['baseline'])
        for name in ['reference','wotan']:
            info[name]=trace[name]['alternate']['holdout']['status'] if trace[name] else None
        result['cases'][key]=info
        if reason!='NUMERIC_GATE_PASSED':
            assert 'residual' not in trace
            continue
        mask=trace['maskFromA']
        assert all(mask[k]==box[k] for k in ['periodDays','epochBtjd','durationHours'])
        assert trace['gateA']==trace['gateB']=='WITHIN'
        d=first/(key+'-autonomous-numerical')
        assert trace['residual']==H(raw(d/'validation.json'))
        row,_=record(d,int(key.split('-')[1]),2)
        assert not row['qualifiedA'] and not trace['secondQualifiedA'] and row['sde']<7
        info['residual']=row
    print(json.dumps(result,indent=2,allow_nan=False))

if __name__=='__main__':
    args=list(map(Path,sys.argv[1:]))
    if len(args)==2: main(*args)
    elif len(args)==3: extension(*args)
    else: raise SystemExit('expected clean resumed or clean follow1 follow2')
