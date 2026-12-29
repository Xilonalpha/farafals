from pathlib import Path
import hashlib,json,struct
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent;p=here.parent
plan=json.loads((here/'PLAN.json').read_text())
raw=(p/'terminal-joint-companions/KOTLIN_INPUT.bin').read_bytes();assert H(raw)==plan['input_sha256'] and raw[:4]==b'JCP1'
n=struct.unpack_from('>i',raw,4)[0];assert n==28918
a=(p/'terminal-control-origin/PLAN.json').read_bytes();b=(p/'terminal-control-origin/RESULT.json').read_bytes()
assert H(a)==plan['earlier_gate_plan_sha256'] and H(b)==plan['earlier_event_result_sha256']
A=json.loads(a)['rows'];B=json.loads(b)['rows'];assert len(A)==len(B)==95
vals=[];events=0
for r,v in zip(A,B,strict=True):
 for k in ('tic','pass','lane','rank','seal_sha256'):assert r[k]==v[k]
 if r['tic']!=259377017:continue
 assert r['B_fits_sha256']==v['B_fits_sha256']=='c2409020fcc0f7b0f392be5223e1da6574a075dd1f3a224f669d1dc5d1883ace'
 x=bytearray(struct.pack('>4d',*r['clock_P_E_H_depthPpm']))
 for ph in v['phase_receipts']:
  x+=struct.pack('>iii',int(ph['phase']*100),ph['covered'],ph['hits'])
  for e in ph['events']:
   x+=struct.pack('>qidd?',e['cycle'],e['retained_rows'],e['drop_sum'],e['required_drop_sum'],e['hit']);events+=1
 vals.append(x)
assert len(vals)==66
buf=b'GWB1'+struct.pack('>i',n)+raw[8:8+n*24]+struct.pack('>i',len(vals))+b''.join(vals)
(here/'ACTUAL_INPUT.bin').write_bytes(buf);print('actual prepared n',n,'clocks',len(vals),'covered event windows',events,'input SHA',H(buf))
