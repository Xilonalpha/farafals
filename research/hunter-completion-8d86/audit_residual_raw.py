"""Independent original FITS verification for the public fixed-plan legacy INDEX_ROSTER case.
Neither the redetection nor the residual nonpromotion is a calibrated probability."""
from pathlib import Path
import sys,math,json,struct,hashlib,numpy as np
from audit_pairs import fits,identity,prepared,solve,kernel,sector,H,reference
from physical import mask
if not __debug__: raise RuntimeError('Assertions required')
root=Path(sys.argv[1]); record=json.loads((root/'terminal-receipt.json').read_text()); assert record['tic']==231717326 and record['campaign']=='INDEX_ROSTER'

def grouped(obs):
    t,f,s=obs; stride=max(2,math.ceil(len(t)/3600)); edges=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)]
    groups=[slice(i,min(i+stride,b)) for a,b in zip(edges,edges[1:]) for i in range(a,b,stride)]
    # Sequential reductions preserve original IEEE operation order.
    mt=np.array([np.add.accumulate(t[g])[-1]/(g.stop-g.start) for g in groups]); mf=np.array([np.add.accumulate(f[g])[-1]/(g.stop-g.start) for g in groups]); me=np.array([math.sqrt(np.add.accumulate(s[g]*s[g])[-1])/(g.stop-g.start) for g in groups]);
    left=mt.searchsorted(mt-.5);right=mt.searchsorted(mt+.5,side='right');scratch=min(len(mt),512); med=[]
    for i,(l,r) in enumerate(zip(left,right)):
        q=np.sort(mf[l:r:max(1,(r-l)//scratch)][:scratch]);k=len(q)
        med.append(mf[i] if k==0 else q[k//2] if k%2 else q[k//2-1]/2+q[k//2]/2)
    med=np.array(med); norm=mf/med-1; keep=np.isfinite(med)&(med>0)&(norm>=-1)&(norm<=.25)
    return mt[keep],norm[keep],(me/med)[keep]

series={}
for p in record['verifiedProducts']:
    x,block=fits([str(record['tic']),str(p['sector']),p['sha256'],str(root/'fits'/(p['sha256']+'.fits'))]); assert len(x[0])==p['rawCadences']
    a=grouped(x);assert len(a[0])==p['retainedCadences'];series[p['lane']]=a
assert set(series)=={'FITS_A','FITS_B'}
a,b=series['FITS_A'],series['FITS_B']; trace=record['analysisLaneTrace']['lanes']; continuation=next(x['detail'] for x in trace if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION');assert continuation['maskBasis']=='LOCAL_A_EPHEMERIS';m=continuation['mask'];pa,pb=mask(a,m['periodDays'],m['epochBtjd'],m['durationHours']),mask(b,m['periodDays'],m['epochBtjd'],m['durationHours']); assert len(pa[0])==continuation['remainingA'] and len(pb[0])==continuation['remainingB']
pass_data={1:(a,b),2:(pa,pb)}; fold=kernel(Path(__file__).with_name('public_fold.so')); checks=[]
for g in record['completedGrids']:
    a,b=pass_data[g['pass']];assert len(a[0])==g['discoveryCadences'];n=g['requestedGridPoints']; lo,hi=g['minimumDays'],g['maximumDays'];step=(math.log(hi)-math.log(lo))/(n-1); periods=np.array([hi*math.exp(-j*step) for j in range(n)]);periods[-1]=lo
    q=g['orderedScoreReadback']['rawArchive']['identitySha256']; s=g['windowCountCheckpointEvidence']['rawStatusArchive']['identitySha256'];p=np.fromfile(root/'ordered-grid-v1'/q[:2]/(q+'.bin'),dtype='>f8',offset=108);c=np.fromfile(root/'ordered-window-counts-v1'/s[:2]/(s+'.bin'),dtype='>i4',offset=104).reshape(n,3)
    score,count=solve(fold,a,g['phaseBins'],periods);assert np.array_equal(count,c[:,0]) and not c[:,1:].any(),(g['pass'],np.sum(count!=c[:,0]));error=float(np.max(abs(score-p)));assert np.allclose(score,p,rtol=1e-10,atol=1e-18),(g['pass'],error)
    sde=float((score.max()-score.mean())/score.std()); d=abs(sde-g['uncensoredBlsSde']);assert d<1e-9 and int(p.argmax())==g['orderedScoreReadback']['firstMaximumOrdinal']
    tie=None
    if int(score.argmax())!=int(p.argmax()):
        # Prefix subtraction changes roundoff but not the physical maximum.
        # Only permit an EXACT archived tie; recompute every tied maximum in
        # original summation order and verify the earliest winner, not a wider tolerance.
        assert p[int(score.argmax())]==p.max()
        tied=np.flatnonzero(p==p.max());assert len(tied)>1
        direct=kernel(Path(__file__).with_name('tie_direct_fold.so'));ds,dc=solve(direct,a,g['phaseBins'],periods[tied]);assert np.array_equal(dc,c[tied,0]);assert np.array_equal(ds,p[tied]),(g['pass'],ds,p[tied]);assert int(tied[ds.argmax()])==int(p.argmax())
        tie=dict(archive_exact_tied_ordinals=tied.tolist(),prefix_winner=int(score.argmax()),first_exact_order_winner=int(tied[ds.argmax()]),all_tied_words_exact=True)
    checks.append(dict(pass_number=g['pass'],periods=n,finite=int(count.sum()),max_abs_error=error,sde_abs_error=d,prepared_input=identity(a),tie=tie))
    print('GRID',checks[-1],file=sys.stderr)
manifest=json.loads((root/'manifest.json').read_text()); native=[]
for j in manifest['nativeStatusRosters']:
    ps=[k for k,(a,b) in pass_data.items() if identity(a)==j['preparedInputSha256']];assert len(ps)==1;pn=ps[0];a,b=pass_data[pn]
    for side in j['sidecars']:
        r=json.loads((root/side['path']).read_text()); assert r['preparedInputSha256']==identity(a)
        decode=lambda s:struct.unpack('>d',struct.pack('>q',int(s)))[0]
        expected=[decode(w) for w in r['originalRawWords']];actual,c=reference(prepared(a),decode(r['trialPeriodBits']),False);assert np.array_equal(actual,expected),(pn,r['rank'],actual,expected)
        native.append(dict(pass_number=pn,rank=r['rank'],word_count=len(actual),exact=True))
assert len(native)==24
# independently verify primary and 3 phase controls per archived fixed A clock
rows=[]
def runbox(label,pn,box,expected,controls=None):
    b=pass_data[pn][1];p=box.get('periodDays',box.get('trialPeriodDays',box.get('period')));d=box.get('depthPpm',box.get('relativeDepth',0)*1e6 if 'relativeDepth' in box else box.get('depth',0));q=dict(periodDays=p,epochBtjd=box.get('epochBtjd',box.get('epoch')),durationHours=box.get('durationHours',box.get('duration')),depthPpm=d)
    got=sector(b,q,0);assert got==tuple(expected[:2]),(label,got,expected);cs=[sector(b,q,k/100) for k in (25,50,75)];assert max(x[1] for x in cs)==expected[2],(label,cs,expected)
    if controls is not None:assert [x['percent'] for x in controls]==[25,50,75] and cs==[(x['covered'],x['hits']) for x in controls]
    rows.append(dict(lane=label,pass_number=pn,covered=got[0],supported=got[1],phase_control_counts=cs,fit_on_B=False))
reviews=[json.loads(p.read_text()) for p in root.glob('reviews/*/*.json')];candidate_review=next(x for x in reviews if x.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW');c=json.loads(candidate_review['diagnostic']['candidateRawJson']);assert H(candidate_review['diagnostic']['candidateRawJson'].encode())==candidate_review['diagnostic']['candidateBytesSha256'];assert c['catalogDisposition']=='TCE_REDETECTED' and candidate_review['diagnostic']['alertEligible'] is False
first=next(x['detail'] for x in trace if x['pass']==1 and x['lane']=='STANDARD_FIXED_B_AND_MORPHOLOGY');runbox('STANDARD',1,c,[first['B_covered'],first['B_supported'],first['B_controlHits']],first['B_phaseControls'])
terminal=next(x['diagnostic'] for x in reviews if 'alternateRankOutcomes' in x['diagnostic']);assert terminal['pass']==2
for pn,diag in [(1,c),(2,terminal)]:
    for r in diag['astropyBls']['trialOutcomes']:
        q=r.get('box');
        if q is None or 'coveredB' not in q:continue
        runbox('NATIVE_'+str(r['rank']),pn,q,[q['coveredB'],q['supportedB'],q['controlB']],q['B_phaseControls'])
alt=terminal['alternateRankOutcomes'];a,b=pass_data[2];periods=np.array([r['trialPeriodDays'] for r in alt]);score,count=solve(fold,a,256,periods)
for i,r in enumerate(alt):
    d=r['discoveryScore'];q=r['box'];assert H(r['aSealPayload'].encode())==r['aSealSha256'];assert math.isclose(score[i],d['rawScore'],rel_tol=1e-10,abs_tol=1e-18) and int(count[i])==d['estimableTemplateWindows']
    if q is not None:runbox('KOTLIN_ALT_'+str(r['rank']),2,q,[q['holdoutCovered'],q['holdoutSupported'],q['holdoutControlHits']],q['B_phaseControls'])
q=terminal['dominantFixedBReview'];runbox('RESIDUAL_STANDARD',2,terminal['dominantTrial'],[q['covered'],q['supported'],q['control']])
# Independently verify the frozen historical TCE identities and one-to-one
# geometric associations, preserving the pre-holdout distinction.
source=Path(sys.argv[2]) if len(sys.argv)>2 else Path(__file__).resolve().parents[2]/'app/src/test/resources/hunter/tic231717326'
a,b=pass_data[1];t=np.r_[a[0],b[0]];assert (float(t[0]),float(t[-1]))==(c['startBtjd'],c['endBtjd'])
local=(c['period'],c['epoch'],c['duration']); tce=[]
for m in c['tceMatches']:
    span,j=m['event'].split(':TCE_'); raw=(source/f'{span}-tce{j}.json').read_bytes(); assert H(raw)==m['sha256'];h=json.loads(raw)['DV Data Header'];assert int(h['TICID'])==231717326 and h['SECTORS']==span and h['EXTNAME']=='TCE_'+j and h['TIMESYS']=='TDB' and h['BJDREFI']==2457000
    archive=(h['TPERIOD'],h['TEPOCH'],h['TDUR']);assert archive==(m['periodDays'],m['epochBtjd'],m['durationHours'])
    pL,eL,dL=max(local,archive,key=lambda z:z[0]);pS,eS,dS=min(local,archive,key=lambda z:z[0]); ratio=min((1,2,3),key=lambda j:abs(pL/pS-j));err=abs(pL-ratio*pS)/pL;tol=min(.1*pS,max(2/1440,(dL+dS)/48));first=math.ceil((t[0]-eL)/pL);last=math.floor((t[-1]-eL)/pL);diff=eL-eS+first*pL;res=diff-round(diff/pS)*pS;drift=pL-ratio*pS;maxerr=max(abs(res),abs(res+(last-first)*drift))
    assert ratio==m['multiple']==1 and err<=.01 and maxerr<=tol and abs(drift)*((t[-1]-t[0])/pL+1)<=2*tol
    assert math.isclose(err,m['relativePeriodError'],abs_tol=1e-14) and math.isclose(maxerr,m['phaseErrorDays'],abs_tol=1e-10) and math.isclose(tol,m['phaseToleranceDays'],abs_tol=1e-14) and last-first+1==m['predictedLongEvents']
    longphase=(t-eL)/pL;shortphase=(t-eS)/pS;lc=np.rint(longphase);sc=np.rint(shortphase);both=(abs(longphase-lc)<=dL/(48*pL))&(abs(shortphase-sc)<=dS/(48*pS));covered=len(np.unique(lc[both]));assert covered>=2 and m['atLeastTwoLongCyclesWithPairedTimingCoverage']
    predates=int(span[-4:])<98;assert predates==m['catalogFitPredatesHoldout'];tce.append(dict(event=m['event'],ratio=ratio,covered_long_cycles=covered,catalog_fit_predates_holdout=predates,maximum_phase_error=maxerr,allowed_phase_error=tol))
assert len(tce)==8
print(json.dumps(dict(scope='INDEPENDENT_ORIGINAL_PUBLIC_FITS_RESIDUAL_MASK_GRID_NATIVE_FIXED_B_REPLAY_NOT_NULL_OR_FAP',grids=checks,native=native,mask=m,retained={str(i):[len(a[0]),len(b[0])] for i,(a,b) in pass_data.items()},candidate_disposition=c['catalogDisposition'],alert_eligible=False,tce_matches=len(c['tceMatches']),independent_tce_associations=tce,fixed_kotlin_ranks=len(alt),fixed_kotlin_windows=int(count.sum()),checks_B=rows,calibrationEligible=False),indent=2,allow_nan=False))
