"""Actual archived INDEX_ROSTER A/B transition; pinned raw FITS and prior source."""
import ast,hashlib,json,math,struct,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505','upstream_residual_raw.py':'dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d','exact-app-residual-success.zip':'44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','public-terminal-231717326-52347294161.zip':'cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'}
for f,h in pins.items():assert H((p/f).read_bytes())==h,f
for src,fn in [('audit_sap_depth.py','hdus'),('upstream_residual_raw.py','grouped')]:
 node=next(x for x in ast.parse((p/src).read_text()).body if isinstance(x,ast.FunctionDef) and x.name==fn)
 exec(compile(ast.Module(body=[node],type_ignores=[]),'<pinned function>','exec'),globals())
root='terminal-output/231717326/custody/'
with zipfile.ZipFile(p/'exact-app-residual-success.zip') as z,zipfile.ZipFile(p/'public-terminal-231717326-52347294161.zip') as orig:
 body=z.read(root+'terminal-receipt.json');rec=json.loads(body);manifest=json.loads(z.read(root+'manifest.json'))
 assert H(body)==manifest['terminalReceiptSha256'] and rec['tic']==231717326
 Path('OLD_TERMINAL.json').write_bytes(body)
 cases={}
 for prod in rec['verifiedProducts']:
  raw=orig.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256']
  hh=list(hdus(raw));ph,h=hh[0][0],hh[1][0]
  assert ph['TICID']==h['TICID']=='231717326' and int(ph['SECTOR'])==prod['sector'] and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0
  dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
  x=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(x[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
  ok=(x['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);assert int(ok.sum())==prod['rawCadences']
  series=grouped((t[ok],f[ok],s[ok]));assert len(series[0])==prod['retainedCadences'];cases[prod['lane']]=series
buf=bytearray(b'RMC1')
counts=[]
for lane in ('FITS_A','FITS_B'):
 series=cases[lane];n=len(series[0]);counts.append(n);buf+=struct.pack('>i',n)
 buf+=np.column_stack(series).astype('>f8').tobytes()
d=next(x['detail'] for x in rec['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='RESIDUAL_CONTINUATION')
assert d['gateA']==d['gateB']=='WITHIN' and d['maskBasis']=='LOCAL_A_EPHEMERIS'
q=d['mask'];buf+=struct.pack('>qddd',rec['tic'],q['periodDays'],q['epochBtjd'],q['durationHours'])
Path('ACTUAL_TRANSITION.bin').write_bytes(buf)
print(json.dumps({'scope':'ACTUAL_ARCHIVED_RESIDUAL_TRANSITION_NO_NEW_FITS','sourcePins':pins,'oldReceiptSha256':H(body),
 'inputSha256':H(buf),'originalRows':counts,'remainingRows':[d['remainingA'],d['remainingB']]},sort_keys=True))
