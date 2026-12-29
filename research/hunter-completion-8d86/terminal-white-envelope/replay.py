"""Full observed A-window envelope, conditioned on existing white error weights.
Same input, exact original native windows, no change to nomination.
"""
import json,sys,ast,hashlib,struct,math
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
prior=p/'terminal-white-information/reconcile.py';assert H(prior.read_bytes())=='0360e2e817d3cdbb0760273f1dafd230187cedee4d5e6d0acd6f6344ecf87d5d'
phase=p/'upstream_phase.py';assert H(phase.read_bytes())=='c7dc42a0c0c866a215dec68ae563735fcfb21cf34f5677ffcc315f098d3ff50a'
fn=next(x for x in ast.parse(phase.read_text()).body if isinstance(x,ast.FunctionDef) and x.name=='reference')
src='\n'.join(phase.read_text().splitlines()[fn.lineno-1:fn.end_lineno])+'\n'
assert src.startswith('def reference(data,p,cyclic):')
# Keep original arithmetic and exact selection. Add a second objective over
# the identical eligible windows, without altering the existing argmax.
src=src.replace('def reference(data,p,cyclic):','def reference_plus_gain(data,p,cyclic):')
src=src.replace('    best=None\n','    best=None\n    bestq=None; bestbox=None; bestqbox=None\n')
a='        scores=np.where(delta>=0,0.5*wi*delta*delta,-np.inf)\n'
b=a+'''        q=np.where(delta>=0,(delta/np.sqrt(1/wi+1/wo))**2,-np.inf)
        qi=int(q.argmax());qv=float(q[qi])
        if math.isfinite(qv) and (bestq is None or qv>bestq):
            bestq=qv;bestqbox=[int(a[qi]),width,float(delta[qi]),float(wi[qi]),float(wo[qi])]
'''
assert src.count(a)==1;src=src.replace(a,b)
a='            best=[score,depth,err,width*d,(int(a[index])*d+width*d/2)%p,depth/err,score]\n';assert src.count(a)==1
src=src.replace(a,a+'            bestbox=[int(a[index]),width]\n')
src=src.replace('    return best,[possible,finite,dips,zero]','    return best,[possible,finite,dips,zero],bestbox,bestq,bestqbox')
exec(compile(src,'exact_original_reference_plus_gain','exec'))
prefix=prior.read_text()
prefix=prefix[:prefix.index('  reviews={}')].replace('rows=[];weights=[]','rows=[];weights=[];native=[];grid=[];coherent=[]')
scope={'__name__':'__main__','reference_plus_gain':reference_plus_gain}
suffix="""
  def read_archive(path):
   entry=next(x for x in m['files'] if x['path']==path)
   raw=z.read(root+path);assert len(raw)==entry['bytes'] and H(raw)==entry['sha256']
   return raw
  for roster in m['nativeStatusRosters']:
   pn=got[roster['preparedInputSha256']];v=prepared(pp[pn]);assert len(roster['sidecars'])==roster['requestedRanks']==12
   for entry in roster['sidecars']:
    b=read_archive(entry['path']);assert H(b)==entry['sha256'];x=json.loads(b);assert x['rank']==entry['rank'] and x['preparedInputSha256']==roster['preparedInputSha256']
    assert H(x['aSealPayload'].encode())==x['aSealSha256']==entry['aSealSha256']
    period=struct.unpack('>d',struct.pack('>q',int(x['trialPeriodBits'])))[0]
    archived=[struct.unpack('>d',struct.pack('>q',int(w)))[0] for w in x['originalRawWords']]
    old,counts,oldbox,newq,newbox=reference_plus_gain(v,period,False)
    assert np.array_equal(old,archived),(tic,pn,entry['rank'],old,archived)
    c=x['measurement']['windowCounts']
    assert counts==[c[k] for k in ('opportunities','finiteInformation','eligibleDip','exactZeroDip')]
    assert c['nonrepresentable']==0
    q0=old[5]**2;assert newq>=q0
    # Compare exact same window index, not approximate orbital equality.
    native.append({'tic':tic,'pass':pn,'rank':x['rank'],'seal_sha256':x['aSealSha256'],'period_bits':x['trialPeriodBits'],'window_counts':c,'original_likelihood':old[0],'original_winner_q':q0,'original_winner_bin_width':oldbox,'maximum_q_over_same_native_windows':newq,'maximum_q_bin_width':newbox[:2],'maximum_q_depth':newbox[2],'maximum_q_inside_information_fraction':newbox[3]/(newbox[3]+newbox[4]),'geometry_changed':oldbox!=newbox[:2],'relative_gain':newq/q0-1})
  for g in r['completedGrids']:
   pn=g['pass'];a=pp[pn];W=math.fsum(1/(a[2]*a[2]));ro=g['orderedScoreReadback']['rawArchive']['identitySha256'];ct=g['windowCountCheckpointEvidence']['rawStatusArchive']['identitySha256']
   b=read_archive('ordered-grid-v1/'+ro[:2]+'/'+ro+'.bin');c=read_archive('ordered-window-counts-v1/'+ct[:2]+'/'+ct+'.bin')
   raw=np.frombuffer(b,dtype='>f8',offset=108).astype(float);counts=np.frombuffer(c,dtype='>i4',offset=104).reshape(-1,3)
   assert len(raw)==len(counts)==g['completedGridPoints'] and np.isfinite(raw).all() and (raw>0).all() and (counts[:,0]>0).all() and not counts[:,1:].any()
   q=raw*raw*W;assert np.isfinite(q).all() and (q>0).all();assert q.argmax()==raw.argmax()==g['orderedScoreReadback']['firstMaximumOrdinal']
   assert int(counts[:,0].sum())==g['windowCountCheckpointEvidence']['finiteInformationWindows']
   grid.append({'tic':tic,'pass':pn,'band':g['band'],'exact_raw_words_sha256':H(b),'exact_window_counts_sha256':H(c),'conditional_q_word_sha256':H(q.astype('>f8').tobytes()),'conditional_q_maximum':float(q.max()),'maximum_ordinal':int(q.argmax()),'periods':len(q),'finite_windows':int(counts[:,0].sum())})
  for c in m['coherentOriginalGridRosters']:
   b=read_archive(c['path']);assert H(b)==c['sha256'];magic,n,d,origin,f0,df=struct.unpack('>4siiddd',b[:36]);assert magic==b'COH1';rec=list(struct.iter_unpack('>dqq',b[36+8*d:]));assert len(rec)==n and sum(x[2] for x in rec)==c['nonrepresentable']==0 and sum(x[1] for x in rec)==c['finite'];assert max(q[0] for q in rec)==c['maximum']
   coherent.append({'tic':tic,'archive_sha256':H(b),'maximum_reported_separate_baselines_q':c['maximum'],'frequencies':n,'finite_templates':c['finite'],'scope':'SEPARATE_BASELINES_RETAINED_NOT_HOMOGENEOUS'})
assert len(native)==48 and len(grid)==10 and len(coherent)==2
assert sum(x['periods'] for x in grid)==41749 and sum(x['finite_windows'] for x in grid)==532324291
assert sum(x['frequencies'] for x in coherent)==31 and sum(x['finite_templates'] for x in coherent)==15872
out={'scope':'OBSERVED_A_LOCAL_SURFACE_GAIN_ENVELOPE_NOT_FAP_OR_FULL_ADAPTIVE_FAMILY','plan_sha256':H((p/'terminal-white-envelope/PLAN.json').read_bytes()),'source_sha256':pins,'native':native,'grid':grid,'coherent':coherent,'FAP':None,'FPP':None,'NFPP':None,'new_photometry':0,'protected_access':False}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
"""
exec(compile(prefix+suffix,'reused_exact_A_preparation_and_comparison','exec'),scope)
