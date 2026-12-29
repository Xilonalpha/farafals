"""Freeze the only two A-only native objective geometry changes before inspecting B."""
import hashlib,sys,json
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
prior=p/'terminal-white-information/reconcile.py';assert H(prior.read_bytes())=='0360e2e817d3cdbb0760273f1dafd230187cedee4d5e6d0acd6f6344ecf87d5d'
env=(p/'terminal-white-envelope/RESULT.json').read_bytes();assert H(env)=='f9ddd098b2cb551ddbab0f569d172a96ec6aed4613ff41a492f0b42a806501ad'
par=(p/'terminal-white-envelope/NATIVE_PARITY.json').read_bytes();assert H(par)=='58e5ab5e3b6c1fcbcda48f4cf994e4c9dec8504f75dceb71c802186f30b0cd24'
selected={(x['tic'],x['pass'],x['rank']):x for x in json.loads(env)['native'] if x['geometry_changed']}
assert set(selected)=={(231717326,1,9),(259377017,1,7)}
idx={(x['tic'],x['pass'],x['rank']):x for x in json.loads(par)['rows']}
prefix=prior.read_text();prefix=prefix[:prefix.index('  reviews={}')].replace('rows=[];weights=[]','rows=[];weights=[];plan=[]')
suffix="""
  for key,sel in selected.items():
   if key[0]!=tic:continue
   _,pn,rank=key
   roster=next(x for x in m['nativeStatusRosters'] if got[x['preparedInputSha256']]==pn)
   entry=next(x for x in roster['sidecars'] if x['rank']==rank)
   b=z.read(root+entry['path']);assert H(b)==entry['sha256'];rec=json.loads(b);assert rec['aSealSha256']==sel['seal_sha256']
   raw=[struct.unpack('>d',struct.pack('>q',int(w)))[0] for w in rec['originalRawWords']]
   new=idx[key]['objective0_raw_return'];t0=float(pp[pn][0][0]);g=json.loads(rec['aSealPayload'])['row']['geometry']
   assert t0+raw[4]==g['epochBtjd'] and raw[3]*24==g['durationHours']
   new_clock=[g['periodDays'],t0+new[4],new[3]*24]
   plan.append({'tic':tic,'pass':pn,'rank':rank,'old_seal_sha256':sel['seal_sha256'],'A_fits_sha256':prod['sha256'],'A_prepared_sha256':roster['preparedInputSha256'],'A_t0':t0,'old_clock':[g[k] for k in ('periodDays','epochBtjd','durationHours')],'old_depth_relative':g['relativeDepth'],'old_q':sel['original_winner_q'],'new_clock':new_clock,'new_clock_binary64':[bits(v) for v in new_clock],'new_depth_relative':new[1],'new_q':sel['maximum_q_over_same_native_windows'],'B_fits_sha256':next(x['sha256'] for x in r['verifiedProducts'] if x['lane']=='FITS_B')})
assert len(plan)==2
print(json.dumps({'scope':'A_ONLY_FIXED_SECONDARY_OBJECTIVE_B_CONTRAST_DEVELOPMENT_NOT_CALIBRATION','A_only_selection_sha256':H(env),'native_objective_parity_sha256':H(par),'selection_rule':'exactly all two changed native within-period geometry winners, not selected on B','B_protocol':'same fixed reference covariance models and original A/B data products; no ephemeris or noise fit on B; all signed controls retained; compare original archived B fit, no promotion or any changed threshold','covariance_models':[[0,.02],[.0004,.02],[.001,.08]],'phase_order':[0,.125,.25,.5,.75],'budget':'two new fixed B clocks x three reference models; preserve only two selected prior B comparison rows; actual Kotlin and separate numerical oracle; no new search/refit','pairs':plan,'protected_access':False,'FAP':None},indent=2,sort_keys=True,allow_nan=False))
"""
scope={'__name__':'__main__','selected':selected,'idx':idx,'env':env,'par':par}
exec(compile(prefix+suffix,'exact_A_only_selection','exec'),scope)
