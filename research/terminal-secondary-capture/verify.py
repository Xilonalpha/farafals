"""Decode every captured actual evaluation, compare with prior independent reconstruction."""
import pathlib,hashlib,struct,json,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=(R/'terminal-secondary-sweet-reconstruction/LOCAL_INDEPENDENT.json').read_bytes();j=json.loads(prior)
b=(R/'terminal-secondary-sweet-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(b)=='998b704d9889f09fac2eab183be62798ff3e1f94f474f8534b3dbc189510e099';assert struct.unpack_from('>i',b)[0]==2
pos=4;data={}
for _ in range(2):
 side,n=struct.unpack_from('>ci',b,pos);pos+=5;data[side.decode()]=np.frombuffer(b,dtype='>f8',offset=pos,count=n*5).reshape(n,5).astype(float);pos+=n*40
assert struct.unpack_from('>i',b,pos)[0]==2;pos+=4
assert (P/'ORDINARY.tsv').read_bytes()==(R/'terminal-secondary-sweet-reconstruction/KOTLIN.tsv').read_bytes()
lines=(P/'CAPTURE.tsv').read_text().splitlines();assert len(lines)==3 and lines[-1]=='UNAVAILABLE_AND_INTERRUPTED_FAIL_CLOSED'
out=[]
for i,line in enumerate(lines[:2]):
 index,status,vis,unav,finite,nonrep,positive,mx,mn,digest,aph,bph=line.split('\t');assert int(index)==i and status=='COMPLETED_FIXED_B_MEASURED'
 p,e,h=struct.unpack_from('>3d',b,pos);pos+=24;assert list((p,e,h))==j['cases'][i]['clock']
 raw=(P/f'LOCAL_TRACE_{i}.bin').read_bytes();assert H(raw)==digest and len(raw)==int(vis)*41
 words=list(struct.iter_unpack('>dBdddii',raw));assert len(words)==int(vis)
 visited=np.array([v[0]for v in words]);state=np.array([v[1]for v in words]);dd=np.array([v[2]for v in words]);ee=np.array([v[3]for v in words]);rat=np.array([v[4]for v in words]);inside=np.array([v[5]for v in words]);outside=np.array([v[6]for v in words])
 assert int((state==0).sum())==int(unav) and int((state==1).sum())==int(finite) and int((state==2).sum())==int(nonrep) and int(((state!=0)&(dd>0)).sum())==int(positive)
 assert np.array_equal(dd/ee,rat) and rat.max()==float(mx) and rat.min()==float(mn)
 a=data['A'];width=h/24/p;ph=(a[:,0]-e)/p;ph=ph-np.floor(ph);sel=(ph>=width/2)&(ph<1-width/2);idx=np.argsort(ph[sel],kind='stable');ph=ph[sel][idx];y=a[sel,3][idx];w=(1/(a[sel,4]**2))[idx]
 edges=np.sort(np.r_[[width,1-width],(ph-width/2)[(ph-width/2>width)&(ph-width/2<1-width)],(ph+width/2)[(ph+width/2>width)&(ph+width/2<1-width)]])
 centers=[]
 for k,v in enumerate(edges):
  if k==0 or k==len(edges)-1:centers.append(v)
  if k>0 and v>edges[k-1]:centers.append(edges[k-1]+(v-edges[k-1])/2)
 assert np.array_equal(visited,np.array(centers))
 lo=np.searchsorted(ph,visited-width/2,side='left');hi=np.searchsorted(ph,visited+width/2,side='left')
 assert np.array_equal(inside,hi-lo) and np.array_equal(outside,len(ph)-inside)
 W=np.r_[0,np.cumsum(w)];Y=np.r_[0,np.cumsum(w*y)];wi=W[hi]-W[lo];wo=W[-1]-wi;fi=Y[hi]-Y[lo];depth=(Y[-1]-fi)/wo-fi/wi;error=np.sqrt(1/wi+1/wo)
 assert np.allclose(dd,depth,atol=1e-14,rtol=1e-10) and np.allclose(ee,error,rtol=1e-10,atol=1e-14)
 winner=int(np.argmax(np.where(dd>0,rat,-np.inf)));assert visited[winner]==float(aph)==float(bph)
 out.append({'clock_index':i,'actual_center_words':len(words),'record_bytes':41,'raw_bytes':len(raw),'ordered_A_words_sha256':digest,'finite':int(finite),'unavailable':int(unav),'nonrepresentable':int(nonrep),'positive_depth':int(positive),'max_signed_ratio':float(mx),'min_signed_ratio':float(mn),'selected_A_and_B_phase_bit_exact':True,'independent_all_ordered_centers_membership_and_ratio_matches':True,'max_independent_depth_abs_difference':float(np.max(np.abs(dd-depth))),'max_independent_error_abs_difference':float(np.max(np.abs(ee-error)))})
assert pos==len(b)
print(json.dumps({'scope':'ACTUAL_RESEARCH_CAPTURE_ORIGINAL_SECONDARY_SELECTION_UNCHANGED_NOT_FAP','all_trace_words':sum(x['actual_center_words']for x in out),'local_raw_trace_bytes':sum(x['raw_bytes']for x in out),'cases':out,'ordinary_prior_72_binary64_and_20_integer_counts_byte_identical':True,'unavailable_and_interrupted_capture_fail_closed':True,'input_sha256':H(b),'capture_output_sha256':H((P/'CAPTURE.tsv').read_bytes()),'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
