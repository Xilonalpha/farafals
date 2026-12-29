from pathlib import Path
import math,json,struct,statistics as st
base=Path(__file__).resolve().parents[1]
h=json.loads((base/'lot95/info.json').read_text())['sample']['DV Data Header']
p,t,d=h['TPERIOD'],h['TEPOCH'],h['TDUR']/24
seen=[]
for file in ['sample','sector3']:
 b=(base/f'lot101/{file}.fits').read_bytes()
 rows=[(a,f) for a,f,e,q in struct.iter_unpack('>d24xffi56x',b[20160:20160+100*int(b[b.index(b'NAXIS2  =')+10:b.index(b'NAXIS2  =')+30])]) if q==0 and math.isfinite(a) and math.isfinite(f)]
 for k in range(math.ceil((rows[0][0]-t)/p),math.floor((rows[-1][0]-t)/p)+1):
  x=[((a-t-p*k)/d,f) for a,f in rows]
  core=[f for r,f in x if abs(r)<.3]
  outside=[f for r,f in x if 1<abs(r)<3]
  print(file,k,len(core),len(outside),1e6*(1-st.mean(core)/st.mean(outside)) if core and outside else None)
  assert len(core)>=25 and len(outside)>180
  depth=1e6*(1-st.mean(core)/st.mean(outside))
  assert 2500<depth<3500
  seen.append(k)
 span=rows[-1][0]-rows[0][0]
 upper=min(30,span*.9)
 width=math.log(upper/.5)
 n=max(220,min(4096,math.ceil(width*span/.025)+1))
 nearest=min((upper*math.exp(-j*width/(n-1)) for j in range(n)),key=lambda v:abs(v-p))
 assert p<upper and abs(nearest-p)*span/p<d/2 and p/256<d
 print('grid',n,nearest,'bin hours',p*24/256)
assert seen==[0,3,4]
