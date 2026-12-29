"""Pack only previously verified public B cadence centers and exact receipt clocks for Kotlin parity."""
import hashlib,json,struct,sys,ast,math,zipfile,collections
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-control-origin'
R=(d/'A_ONLY_RESULT.json').read_bytes();assert H(R)=='586b831466d00307d9074f77e8c841d8c3a3a3c92849846b9d404770d6e3d8fd';pairs={(x['tic'],x['pass'],x['lane'],x['rank']):x for x in json.loads(R)['rows']}
official=(p/'dvr-metadata/SPOC_DVR_RESULT.json').read_bytes();assert H(official)=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3';O=json.loads(official)
audit=d/'audit.py';assert H(audit.read_bytes())=='bb9e4893bd4ea93bd805207272d3e40404e5bab1f9a3e35316cabc1c1c080bf3'
prefix=audit.read_text();prefix=prefix[:prefix.index('  for row in [v for v in plan[\'rows\'] if v[\'tic\']==tic]:')]
suffix="""
  A=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_A')
  ae=[x for x in O['events'] if x['tic']==str(tic) and x['sector']==A['sector']]
  for pn,B in pp.items():
   datasets.append((tic,pn,B[0],ae))
  route_rows.extend([v for v in plan['rows'] if v['tic']==tic])
assert len(datasets)==3 and len(route_rows)==95
buf=bytearray(b'ACO1');buf+=struct.pack('>i',len(datasets))
for tic,pn,t,ae in datasets:
 buf+=struct.pack('>iii',tic,pn,len(t))+t.astype('>f8').tobytes()+struct.pack('>i',len(ae))
 for e in ae:
  f=e['fit'];buf+=struct.pack('>idddddd',e['tce'],f['orbitalPeriodDays']['value'],f['transitEpochBtjd']['value'],f['transitDurationHours']['value'],f['orbitalPeriodDays']['uncertainty'],f['transitEpochBtjd']['uncertainty'],f['transitDurationHours']['uncertainty'])
buf+=struct.pack('>i',len(route_rows));events=0
for row in route_rows:
 key=(row['tic'],row['pass'],row['lane'],row['rank']);x=pairs[key];P,E,h,_=row['clock_P_E_H_depthPpm'];buf+=struct.pack('>iiddd',row['tic'],row['pass'],P,E,h)
 for ph in x['phases']:
  buf+=struct.pack('>di',ph['phase'],len(ph['events']))
  for q in ph['events']:
   events+=1;buf+=struct.pack('>iiiiii',q['cycle'],q['retained_rows'],q['A_catalog_nominal_union'],q['A_catalog_certain_union'],q['A_catalog_possible_union'],len(q['A_individual']))
   for e in q['A_individual']:buf+=struct.pack('>iiii',e['A_TCE'],e['nominal_rows'],e['certain_under_parameter_box_rows'],e['possible_under_parameter_box_rows'])
assert events==8637
(d/'KOTLIN_INPUT.bin').write_bytes(buf);print(len(buf),H(buf),events)
"""
scope={'__name__':'__main__','O':O,'pairs':pairs,'datasets':[],'route_rows':[]};exec(compile(prefix+suffix,'reuse_B_time_rows','exec'),scope)
