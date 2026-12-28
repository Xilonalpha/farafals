"""Rebuild the frozen public development A/B binary input without new downloads."""
from pathlib import Path
import hashlib,sys,struct,json,shutil
import numpy as np
from audit_pairs import fits,flatten,identity,H
if not __debug__: raise RuntimeError('Assertions required')
source,custody,inputs,out=map(Path,sys.argv[1:]);out.mkdir(exist_ok=False)
plan_file=Path(__file__).with_name('TOI270_NUISANCE_PLAN.json');raw=plan_file.read_bytes();assert H(raw)=='0761cb3598ecc1aaf337d477e376fde579d9bfd4b988b4162b0afbd8e20bee3c';plan=json.loads(raw);rec_raw=(custody/'terminal-receipt.json').read_bytes();assert H(rec_raw)==plan['terminal_sha256'];rec=json.loads(rec_raw);assert rec['tic']==259377017 and plan['no_B_fit'] and not plan['calibrationEligible']
for q in plan['nuisance']:
 f=inputs/('s0097-s0097-'+q['tce'].replace('TCE_','tce')+'.json');assert H(f.read_bytes())==q['sha256'];v=json.loads(f.read_text())['DV Data Header'];assert [v['TPERIOD'],v['TEPOCH'],v['TDUR']/24]==q['template'] and v['SECTORS']=='s0097-s0097' and v['TIMESYS']=='TDB' and v['TICID']==259377017
for v in rec['verifiedProducts']:
 x,_=fits([str(rec['tic']),str(v['sector']),v['sha256'],str(custody/'fits'/(v['sha256']+'.fits'))]);a=flatten(x,None);name=v['lane'][-1];b=struct.pack('>i',len(a[0]))+np.column_stack(a).astype('>f8').tobytes();q=plan['data'][name];assert q['sha256']==H(b) and q['rows']==len(a[0]) and q['prepared_identity']==identity(a);(out/(name+'.bin')).write_bytes(b)
for n,sha in plan['source_sha256'].items():assert H((source/n).read_bytes())==sha
s=(source/'TessFitsLightCurveEngine.kt').read_text();i=s.index('data class RawFitsCadence(');j=s.index('\n\ndata class BlsPeriodogramPoint',i);(out/'ExactRawFitsCadence.kt').write_text('package com.synthesis.engine.xilon\n\n'+s[i:j]+'\n');shutil.copyfile(plan_file,out/'PLAN.json')
print('FROZEN_A_ONLY_PLAN_AND_INPUTS_VERIFIED')
