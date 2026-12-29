"""Compare the previously retained public host replay with the exact app replay.
Only exact review-ID rebinding and explicit writer identity are normalized.
Not an independence, completeness or FAP claim."""
import json,hashlib,sys
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
old,new=map(Path,sys.argv[1:3])
read=lambda p:json.loads(p.read_bytes())
a,b=[read(x/'terminal-receipt.json') for x in (old,new)]
assert a['tic']==b['tic']==15363900
assert a['workerScientificDecision']==b['workerScientificDecision']=='hunter1|A_BELOW_THRESHOLD'
assert a['receiptWriterBuild']['source_exact_git_commit'] is None
assert b['receiptWriterBuild']['source_exact_git_commit']=='5dff56ed0ac060376a1dd0ab2d8df57b7070b37f'
assert b['receiptWriterBuild']['app_application_id']=='com.syntesys.debug' and b['receiptWriterBuild']['source_git_state']=='CLEAN'
assert a['operationalBinaryEndpoint']['status']=='INCOMPLETE' and a['operationalBinaryEndpoint']['reasons']==['EXACT_CLEAN_BUILD_REQUIRED']
assert b['operationalBinaryEndpoint']['status']=='COMPLETE_FIXED_OPERATIONAL_POLICY' and b['operationalBinaryEndpoint']['binaryDecision']==0
assert not b['operationalBinaryEndpoint']['calibrationEligible']
assert b['terminalFamilyEndpoint']['unresolvedLanes']==[] and b['terminalFamilyEndpoint']['completeFamilyMaximum'] is None and not b['terminalFamilyEndpoint']['calibrationEligible']
archives={}
for folder in ['ordered-grid-v1','ordered-window-counts-v1','coherent-original-grid-v1']:
 x=sorted(H(p.read_bytes()) for p in (old/folder).rglob('*.bin'))
 y=sorted(H(p.read_bytes()) for p in (new/folder).rglob('*.bin'));assert x==y
 archives[folder]=len(x)
def rank(root):
 r={read(p)['rank']:read(p) for p in root.glob('native-rank-status-v2/*/*.json')}
 assert set(r)==set(range(1,13));return r
A,B=map(rank,(old,new))
for i in A:assert A[i]['originalRawWords']==B[i]['originalRawWords'] and A[i]['trialPeriodBits']==B[i]['trialPeriodBits'] and A[i]['preparedInputSha256']==B[i]['preparedInputSha256']
def key(x):return (x.get('reviewLane','STANDARD_TERMINAL'),x.get('diagnostic',{}).get('minimumDays'),x.get('diagnostic',{}).get('maximumDays'),x.get('diagnostic',{}).get('spectrumIdentitySha256'))
def read_reviews(root):
 result={}
 for p in root.glob('reviews/*/*.json'):
  x=read(p);k=key(x);assert k not in result and H(p.read_bytes())==p.stem;result[k]=(p.stem,x)
 return result
A,B=map(read_reviews,(old,new));assert set(A)==set(B) and len(A)==7
mapping={A[k][0]:B[k][0] for k in A}
assert len(mapping)==len(set(mapping.values()))==7
changes=[]
def replace(x):
 if isinstance(x,str) and x in mapping:changes.append(x);return mapping[x]
 if isinstance(x,list):return [replace(v) for v in x]
 if isinstance(x,dict):return {k:replace(v) for k,v in x.items()}
 return x
for k in A:
 oa,na=dict(A[k][1]),dict(B[k][1])
 assert oa.pop('receiptWriterBuild')==a['receiptWriterBuild'] and na.pop('receiptWriterBuild')==b['receiptWriterBuild']
 # Only exact links to the rehashed (writer-bound) review bodies change.
 assert replace(oa)==na
assert len(changes)==4
print(json.dumps({'scope':'EXACT_ACTUAL_APP_VERSUS_PREVIOUS_HOST_PUBLIC_REGRESSION_NOT_CALIBRATION',
 'raw_archives_byte_identical':archives,'native_ranks_exact_raw_words':12,
 'reviews_exact_after_explicit_writer_identity_and_review_reference_rebinding':7,
 'verified_review_reference_rebindings':len(changes),'scientific_decision':b['workerScientificDecision'],
 'prior_operational_endpoint':a['operationalBinaryEndpoint']['status'],
 'actual_operational_endpoint':b['operationalBinaryEndpoint']['status'],'actual_operational_binary':0,
 'unresolved_declared_lanes':0,'scientific_family_reasons':b['terminalFamilyEndpoint']['reasons'],
 'actual_fap':None,'calibrationEligible':False},indent=2,sort_keys=True))
