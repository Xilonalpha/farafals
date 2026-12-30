"""Independent vectorized count parity; no protected roster access."""
import pathlib,json,hashlib,pandas as pd,numpy as np
p=pathlib.Path(__file__).resolve().parent;plan=json.loads((p/'PLAN.json').read_bytes());r=json.loads((p/'RESULT.json').read_bytes())
def pin(file,digest):assert hashlib.sha256(file.read_bytes()).hexdigest()==digest;return file
old=pd.read_csv(pin(p.parent/'kepler-dr25-searched/STELLAR_ROWS.csv',plan['stellar_original_sha256']),dtype={'kepid':'int64'})
new=pd.read_csv(pin(p/'TPS_SUPPLEMENT.csv',plan['supplement_sha256']),dtype={'kepid':'int64'})
v=old.merge(new,on='kepid',validate='one_to_one');assert len(v)==200038
D='01p5 02p0 02p5 03p0 03p5 04p5 05p0 06p0 07p5 09p0 10p5 12p0 12p5 15p0'.split()
m=v[['mesthres'+d for d in D]].to_numpy(float);t=v[['timeout'+d for d in D]].to_numpy(float);c=v[['rrmscdpp'+d for d in D]].to_numpy(float)
noisy={int(x) for x in pin(p/'DR25_DEModel_NoisyTargetList.txt',plan['noisy_list_sha256']).read_text().splitlines() if x.strip() and not x.startswith('#')};n=v.kepid.isin(noisy).to_numpy();complete=(m==7.1).all(axis=1)&(t==0).all(axis=1)&(np.isfinite(c)&(c>0)).all(axis=1)
frame={a['kic'] for a in json.loads(pin(p.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',plan['frame_sha256']).read_bytes())};alias={a['kic'] for a in json.loads(pin(p.parent/'kepler-gaia-dr2-public/PRIVATE_DR2_IDENTITY_FRAME.json',plan['dr2_frame_sha256']).read_bytes())}
verified={}
for g,mask in [('whole_public',np.ones(len(v),bool)),('cohort_1189',v.kepid.isin(frame).to_numpy()),('alias_809',v.kepid.isin(alias).to_numpy())]:
 actual={'rows':int(mask.sum()),'all_14_three_conditions':int((mask&complete).sum()),'published_noisy_model_flag':int((mask&n).sum()),'published_noisy_model_flag_and_14_complete':int((mask&n&complete).sum()),'all_14_timeout_zero':int((mask&(t==0).all(axis=1)).sum()),'all_14_MES_nominal':int((mask&(m==7.1).all(axis=1)).sum()),'all_14_positive_CDPP':int((mask&(np.isfinite(c)&(c>0)).all(axis=1)).sum())}
 assert all(r['groups'][g][k]==x for k,x in actual.items());count=0
 for j,d in enumerate(D):
  q={'MES_nominal':int((mask&(m[:,j]==7.1)).sum()),'MES_above_nominal':int((mask&(m[:,j]>7.1)).sum()),'MES_missing':int((mask&~np.isfinite(m[:,j])).sum()),'timeout0':int((mask&(t[:,j]==0)).sum()),'timeout1':int((mask&(t[:,j]==1)).sum()),'timeout2':int((mask&(t[:,j]==2)).sum()),'timeout_missing_invalid':int((mask&~np.isin(t[:,j],[0,1,2])).sum()),'CDPP_positive':int((mask&np.isfinite(c[:,j])&(c[:,j]>0)).sum())}
  assert all(r['by_duration'][g][d][k]==x for k,x in q.items());count+=len(q)
 verified[g]={'aggregate_counts_verified':len(actual),'duration_counts_verified':count,'complete_without_published_noisy_flag':int((mask&complete&~n).sum())}
print(json.dumps({'independent_vectorized_parity':True,'checks':verified,'protected_data_accessed':False},indent=2,sort_keys=True))
