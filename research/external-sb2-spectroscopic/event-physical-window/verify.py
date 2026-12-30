import json,pathlib
p=pathlib.Path(__file__).parent
j=json.loads((p/'RESULT.json').read_text())
assert (p/'RESULT.json').read_bytes()==(p/'RESULT.verify.json').read_bytes()
assert (p/'KOTLIN.tsv').read_bytes()==(p/'KOTLIN.verify.tsv').read_bytes()
a=0;worst=0;seen=set()
for l in (p/'KOTLIN.tsv').read_text().splitlines():
 i,mode,*v=l.split();key=int(i),mode;assert key not in seen;seen.add(key)
 r=j['all_rows'][int(i)]['modes'][mode]
 q=[r[k]for k in ['p_distance','s_distance','half_orbit_extra_width','common_width','unexplained_phase']]
 assert len(v)==len(q)
 for x,y in zip(map(float,v),q):a+=1;worst=max(worst,abs(x-y));assert abs(x-y)<1e-12
assert len(seen)==50 and a==250
print(json.dumps({'comparisons':a,'max_abs_phase_error':worst,'repeat_exact':True},sort_keys=True,indent=2))
