"""Independent fixed A-only clock replay on actual B, no refitting or FAP."""
from audit_pairs import fits,flatten,solve,kernel,sector,H
import numpy as np
import pathlib,json,sys,math
if not __debug__: raise RuntimeError("Assertions required")
root=pathlib.Path(sys.argv[1]); record=json.loads((root/'terminal-receipt.json').read_text()); data={}
for p in record['verifiedProducts']:
    x,_=fits([str(record['tic']),str(p['sector']),p['sha256'],str(root/'fits'/(p['sha256']+'.fits'))]);data[p['lane']]=flatten(x,None)
a,b=data['FITS_A'],data['FITS_B']; rows=[]
reviews=[json.loads(p.read_text()) for p in root.glob('reviews/*/*.json')]
terminal=next(q['diagnostic'] for q in reviews if 'alternateRankOutcomes' in q['diagnostic'])
def runbox(label,box,expected,controls=None):
    p=box.get('periodDays',box.get('trialPeriodDays'))
    depth=box.get('depthPpm',box.get('relativeDepth',0)*1e6)
    box=dict(periodDays=p,epochBtjd=box['epochBtjd'],durationHours=box['durationHours'],depthPpm=depth)
    got=sector(b,box,0); assert got==tuple(expected[:2]),(label,got,expected)
    cs=[sector(b,box,k/100) for k in (25,50,75)]
    assert max(x[1] for x in cs)==expected[2],(label,cs,expected)
    if controls is not None:
        assert [x['percent'] for x in controls]==[25,50,75]
        assert cs==[(x['covered'],x['hits']) for x in controls],(label,cs,controls)
    rows.append(dict(lane=label,covered=got[0],supported=got[1],phase_control_counts=cs,fit_on_B=False))
fold=kernel(pathlib.Path(__file__).with_name('public_fold.so'))
alt=terminal['alternateRankOutcomes']; periods=np.array([r['trialPeriodDays'] for r in alt]);score,count=solve(fold,a,256,periods)
for i,r in enumerate(alt):
    d=r['discoveryScore'];q=r['box'];assert H(r['aSealPayload'].encode())==r['aSealSha256'];assert math.isclose(score[i],d['rawScore'],rel_tol=1e-10,abs_tol=1e-18) and int(count[i])==d['estimableTemplateWindows']
    runbox('KOTLIN_ALT_'+str(r['rank']),q,[q['holdoutCovered'],q['holdoutSupported'],q['holdoutControlHits']],q['B_phaseControls'])
for r in terminal['astropyBls']['trialOutcomes']:
    q=r['box'];assert H(r['aSealPayload'].encode())==r['aSealSha256'];runbox('NATIVE_'+str(r['rank']),q,[q['coveredB'],q['supportedB'],q['controlB']],q['B_phaseControls'])
q=terminal['dominantFixedBReview'];runbox('STANDARD',terminal['dominantTrial'],[q['covered'],q['supported'],q['control']])
for rev in reviews:
    d=rev['diagnostic']; lane=rev.get('reviewLane');
    if lane=='SHORT_PERIOD':
        q=d['maskedHoldoutEvidence']['baseline'];assert not d['maskedHoldoutEvidence']['applied'];runbox('SHORT_OR_ULTRA',d['dominantTrial'],[q['covered'],q['supported'],q['control']])
    if lane=='DENSE_PHASE_FIXED_B_REVIEW':
        nom=next(x['diagnostic'] for x in reviews if x.get('reviewLane')=='DENSE_PHASE_A_ONLY_NOMINATION');runbox('DENSE',nom,[d['B_covered'],d['B_supported'],d['B_controlHits']])
    if lane=='COHERENT_FIXED_B_REVIEW':
        nom=next(x['diagnostic'] for x in reviews if x.get('reviewLane')=='COHERENT_A_ONLY_NOMINATION');q=d['heldout']['baseline'];assert not d['heldout']['applied'];runbox('COHERENT',nom,[q['covered'],q['supported'],q['control']])
print(json.dumps(dict(scope='INDEPENDENT_FIXED_A_EPHEMERIDES_RAW_B_REPLAY_NOT_FAP',fixed_kotlin_ranks=len(alt),fixed_kotlin_windows=int(count.sum()),checks=len(rows),phase_checks=len(rows)*4,rows=rows,calibrationEligible=False),indent=2))
